<script setup lang="ts">
import {
  ChatDotRound,
  CollectionTag,
  Connection,
  Notification,
  RefreshRight,
  SwitchButton,
  WalletFilled,
  UserFilled,
} from '@element-plus/icons-vue'
import { ElMessageBox } from 'element-plus'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import UserHoverCard from './UserHoverCard.vue'
import { requestDesktopNotificationPermission, showDesktopNotification } from '../lib/attention'
import { api, unwrap } from '../lib/api'
import { resolveAssetUrl } from '../lib/assets'
import { clearPendingCallInvite, savePendingCallInvite } from '../lib/callInbox'
import { loadMutedConversationIds, playNotificationTone, resolveConversationAlertTone } from '../lib/notificationPreferences'
import { fetchWeatherSnapshot, type WeatherSnapshot } from '../lib/weather'
import { createChatSocket, type ChatSocket } from '../lib/ws'
import { useAuthStore } from '../stores/auth'
import type {
  AuthUser,
  CallInvitePayload,
  Conversation,
  MessageEnvelope,
  UserPresenceStatus,
  WsEvent,
} from '../types'

const props = defineProps<{
  profile: AuthUser | null
  requestCount?: number
  momentNoticeCount?: number
  interactionUnreadCount?: number
}>()

const emit = defineEmits<{
  refresh: []
  logout: []
  changeStatus: [status: UserPresenceStatus]
}>()

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const weather = ref<WeatherSnapshot | null>(null)
const callSocket = ref<ChatSocket | null>(null)
const callPromptVisible = ref(false)
const globalConversations = ref<Conversation[]>([])
const globalConversationSubscriptions = new Map<number, { unsubscribe: () => void }>()

const navItems = computed(() => [
  { key: 'chat', label: '聊天', path: '/chat', icon: ChatDotRound },
  { key: 'contacts', label: '联系人', path: '/contacts', icon: Connection },
  { key: 'groups', label: '群聊', path: '/groups', icon: UserFilled },
  { key: 'requests', label: '申请', path: '/requests', icon: Notification, badge: props.requestCount || 0 },
  { key: 'interactions', label: '互动', path: '/interactions', icon: Notification, badge: props.interactionUnreadCount || 0 },
  { key: 'moments', label: '朋友圈', path: '/moments', icon: ChatDotRound, dot: Boolean(props.momentNoticeCount) },
  { key: 'favorites', label: '收藏', path: '/favorites', icon: CollectionTag },
  { key: 'wallet', label: '钱包', path: '/wallet', icon: WalletFilled },
])

const statusOptions: Array<{ label: string, value: UserPresenceStatus }> = [
  { label: '在线', value: 'ONLINE' },
  { label: '忙碌', value: 'BUSY' },
  { label: '离开', value: 'AWAY' },
  { label: '隐身', value: 'INVISIBLE' },
  { label: 'Q我吧', value: 'Q_ME' },
  { label: '勿扰', value: 'DO_NOT_DISTURB' },
]

const currentStatusLabel = computed(() =>
  statusOptions.find((item) => item.value === props.profile?.status)?.label || '在线',
)
const profileNickname = computed(() => props.profile?.nickname || '用户')
const profileUsername = computed(() => props.profile?.username || 'guest')
const profileInitial = computed(() => profileNickname.value.slice(0, 1))

function isActive(path: string) {
  return route.path === path
}

function openProfile() {
  void router.push({ path: '/chat', query: { ...route.query, dialog: 'profile' } })
}

function weatherSummaryText() {
  if (!weather.value) {
    return '天气加载中'
  }
  return `${weather.value.temperatureText} · ${weather.value.summary}`
}

async function loadWeather(force = false) {
  try {
    const snapshot = await fetchWeatherSnapshot({ force })
    weather.value = snapshot
  } catch {
    weather.value = {
      locationLabel: '暂时无法定位当前位置',
      temperatureText: '--',
      icon: '☁',
      summary: '天气不可用',
      stale: true,
    }
  }
}

async function showIncomingCallPrompt(payload: CallInvitePayload) {
  if (callPromptVisible.value) {
    return
  }
  callPromptVisible.value = true
  const callLabel = payload.callType === 'video' ? '视频通话' : '语音通话'
  try {
    await ElMessageBox.confirm(`${payload.fromNickname} 正在邀请你进行${callLabel}，是否前往聊天页处理来电？`, '来电提醒', {
      confirmButtonText: '前往处理',
      cancelButtonText: '稍后处理',
      type: 'warning',
      distinguishCancelAndClose: true,
    })
    await router.push({ path: '/chat', query: { conversationId: String(payload.conversationId) } })
  } catch {
    // Keep the pending invite in session storage for later handling.
  } finally {
    callPromptVisible.value = false
  }
}

function buildMessagePreview(payload: MessageEnvelope) {
  switch (payload.contentType) {
    case 'IMAGE':
      return '[图片]'
    case 'AUDIO':
      return '[语音]'
    case 'FILE':
      return '[文件]'
    case 'RECALL':
      return '这条消息已被撤回。'
    case 'SYSTEM':
      return payload.systemMeta?.summaryText || payload.content || '系统消息'
    default:
      return payload.content
  }
}

function buildNotificationTitle(conversation: Conversation, payload: MessageEnvelope) {
  if (conversation.type === 'GROUP') {
    return `${payload.sender.nickname} · ${conversation.title}`
  }
  return conversation.privatePeerNickname || conversation.title
}

function buildNotificationBody(conversation: Conversation, payload: MessageEnvelope) {
  const preview = buildMessagePreview(payload)
  if (conversation.type === 'GROUP') {
    return `${payload.sender.nickname}: ${preview}`
  }
  return preview
}

function clearGlobalConversationSubscriptions() {
  globalConversationSubscriptions.forEach((subscription) => subscription.unsubscribe())
  globalConversationSubscriptions.clear()
}

function isConversationMuted(conversationId: number) {
  return loadMutedConversationIds(props.profile?.id).includes(conversationId)
}

async function loadGlobalConversations() {
  if (!authStore.token) {
    globalConversations.value = []
    clearGlobalConversationSubscriptions()
    return
  }
  globalConversations.value = await unwrap<Conversation[]>(api.get('/api/conversations'))
  if (!callSocket.value?.client.connected) {
    return
  }
  clearGlobalConversationSubscriptions()
  globalConversations.value.forEach((conversation) => {
    const subscription = callSocket.value?.subscribeConversation(conversation.id, (event) => {
      void handleGlobalConversationEvent(event)
    })
    if (subscription) {
      globalConversationSubscriptions.set(conversation.id, subscription)
    }
  })
}

async function handleGlobalConversationEvent(event: WsEvent) {
  if (route.path === '/chat') {
    return
  }
  if (event.type === 'CALL_ENDED') {
    clearPendingCallInvite()
    return
  }
  if (event.type === 'CALL_INVITE') {
    const payload = event.payload as CallInvitePayload
    if (payload.fromUserId === props.profile?.id) {
      return
    }
    if (props.profile?.status !== 'DO_NOT_DISTURB') {
      const tone = resolveConversationAlertTone(props.profile?.id, payload.conversationId, payload.fromUserId)
      void playNotificationTone(tone)
    }
    savePendingCallInvite(payload)
    await showIncomingCallPrompt(payload)
    return
  }
  if (event.type === 'CONVERSATION_UPDATED') {
    await loadGlobalConversations().catch(() => {})
    return
  }
  if (event.type !== 'MESSAGE_CREATED') {
    return
  }
  const payload = event.payload as MessageEnvelope
  if (payload.sender.id === props.profile?.id) {
    return
  }
  let conversation = globalConversations.value.find((item) => item.id === event.conversationId) ?? null
  if (!conversation) {
    await loadGlobalConversations().catch(() => {})
    conversation = globalConversations.value.find((item) => item.id === event.conversationId) ?? null
  }
  if (!conversation || isConversationMuted(conversation.id)) {
    return
  }
  if (props.profile?.status !== 'DO_NOT_DISTURB') {
    const tone = resolveConversationAlertTone(
      props.profile?.id,
      conversation.id,
      conversation.type === 'PRIVATE' ? (conversation.privatePeerUserId ?? null) : null,
    )
    void playNotificationTone(tone)
  }
  if (props.profile?.status !== 'DO_NOT_DISTURB' && props.profile?.status !== 'Q_ME') {
    showDesktopNotification({
      title: buildNotificationTitle(conversation, payload),
      body: buildNotificationBody(conversation, payload),
      icon: payload.sender.avatarUrl ? resolveAssetUrl(payload.sender.avatarUrl) : resolveAssetUrl(conversation.avatarUrl),
      tag: `conversation-${conversation.id}`,
    })
  }
}

async function handleGlobalUserEvent(event: WsEvent) {
  if (route.path === '/chat') {
    return
  }
  if (event.type === 'CALL_ENDED') {
    clearPendingCallInvite()
    return
  }
  if (event.type === 'CALL_INVITE') {
    const payload = event.payload as CallInvitePayload
    if (payload.fromUserId === props.profile?.id) {
      return
    }
    if (props.profile?.status !== 'DO_NOT_DISTURB') {
      const tone = resolveConversationAlertTone(props.profile?.id, payload.conversationId, payload.fromUserId)
      void playNotificationTone(tone)
    }
    savePendingCallInvite(payload)
    await showIncomingCallPrompt(payload)
  }
}

function connectGlobalCallSocket() {
  if (!authStore.token) {
    return
  }
  const socket = createChatSocket(authStore.token)
  callSocket.value = socket
  socket.connect(() => {
    void loadGlobalConversations().catch(() => {})
    socket.subscribeUser((event) => {
      void handleGlobalUserEvent(event)
    })
  })
}

function handleRefreshClick() {
  void loadGlobalConversations().catch(() => {})
  emit('refresh')
}

onMounted(() => {
  authStore.hydrate()
  void loadWeather()
  requestDesktopNotificationPermission()
  connectGlobalCallSocket()
})

watch(
  () => props.profile?.id,
  (userId) => {
    if (!userId) {
      globalConversations.value = []
      clearGlobalConversationSubscriptions()
      return
    }
    void loadGlobalConversations().catch(() => {})
  },
)

watch(
  () => route.path,
  () => {
    if (!authStore.token) {
      return
    }
    void loadGlobalConversations().catch(() => {})
  },
)

onBeforeUnmount(() => {
  clearGlobalConversationSubscriptions()
  callSocket.value?.disconnect()
  callSocket.value = null
})
</script>

<template>
  <div class="desktop-shell">
    <aside class="desktop-nav">
      <div class="desktop-brand">
        <div class="desktop-brand-top">
          <UserHoverCard
            v-if="profile"
            :user="{
              userId: profile.id,
              username: profile.username,
              nickname: profile.nickname,
              avatarUrl: profile.avatarUrl,
              signature: profile.signature,
              statusLabel: currentStatusLabel,
            }"
            primary-action-label="修改资料"
            @primary-action="openProfile"
          >
            <button class="desktop-avatar-trigger" type="button" @click="openProfile">
              <img v-if="profile.avatarUrl" :src="resolveAssetUrl(profile.avatarUrl)" alt="profile avatar" class="desktop-avatar-image" />
              <div v-else class="desktop-avatar">{{ profile.nickname.slice(0, 1) }}</div>
            </button>
          </UserHoverCard>
          <button v-else class="desktop-avatar-trigger" type="button" @click="openProfile">
            <div class="desktop-avatar">{{ profileInitial }}</div>
          </button>
        </div>
        <div class="desktop-brand-copy">
          <strong>{{ profileNickname }}</strong>
          <span>@{{ profileUsername }}</span>
          <el-dropdown v-if="profile" trigger="click" @command="emit('changeStatus', $event as UserPresenceStatus)">
            <button class="desktop-status-chip desktop-status-chip-strong" type="button">
              当前状态：{{ currentStatusLabel }}
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item
                  v-for="option in statusOptions"
                  :key="option.value"
                  :command="option.value"
                >
                  {{ option.label }}
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <p v-if="profile?.signature" class="desktop-signature">{{ profile.signature }}</p>
          <div class="desktop-weather-card" :class="{ 'desktop-weather-card-stale': weather?.stale }">
            <span class="desktop-weather-icon">{{ weather?.icon || '☁' }}</span>
            <div class="desktop-weather-copy">
              <strong>{{ weatherSummaryText() }}</strong>
              <span>{{ weather?.locationLabel || '正在获取地区信息' }}</span>
            </div>
          </div>
        </div>
      </div>

      <nav class="desktop-nav-list">
        <button
          v-for="item in navItems"
          :key="item.key"
          class="desktop-nav-item"
          :class="{ active: isActive(item.path) }"
          @click="router.push(item.path)"
        >
          <component :is="item.icon" class="desktop-nav-icon" />
          <span>{{ item.label }}</span>
          <em v-if="item.badge" class="desktop-nav-badge">{{ item.badge }}</em>
          <i v-else-if="item.dot" class="desktop-nav-dot" />
        </button>
      </nav>

      <div class="desktop-nav-actions">
        <button class="desktop-nav-icon-button" type="button" title="刷新" @click="handleRefreshClick">
          <RefreshRight />
        </button>
        <button class="desktop-nav-icon-button" type="button" title="退出" @click="emit('logout')">
          <SwitchButton />
        </button>
      </div>
    </aside>

    <section class="desktop-content">
      <slot />
    </section>
  </div>
</template>
