<script setup lang="ts">
import { Edit, Search } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppShell from '../components/AppShell.vue'
import { useShellData } from '../composables/useShellData'
import { resolveAssetUrl } from '../lib/assets'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import {
  loadConversationTonePreferences,
  loadSpecialCareToneDefaultConversationIds,
  markSpecialCareToneDefaultConversation,
  persistConversationTonePreferences,
  syncSpecialCareUserIds,
  unmarkSpecialCareToneDefaultConversation,
} from '../lib/notificationPreferences'
import { createChatSocket, type ChatSocket } from '../lib/ws'
import { useAuthStore } from '../stores/auth'
import type {
  Conversation,
  Friend,
  FriendGroup,
  UserSearchResult,
  MessageSearchResult,
  PresenceChangedPayload,
  TypingPayload,
  WsEvent,
} from '../types'

const {
  profile,
  friends,
  friendGroups,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  changePresenceStatus,
  formatUserStatus,
  statusIcon,
  logout,
} = useShellData()
const authStore = useAuthStore()
const router = useRouter()

const activeFriendGroup = ref<'special-care' | 'all' | number>('all')
const friendGroupDialogVisible = ref(false)
const moveGroupDialogVisible = ref(false)
const friendProfileVisible = ref(false)
const friendGroupForm = ref({ id: null as number | null, groupName: '' })
const moveGroupTarget = ref<Friend | null>(null)
const moveGroupId = ref<number | null>(null)
const activeFriendProfile = ref<Friend | null>(null)
const socket = ref<ChatSocket | null>(null)
const privateConversationMap = ref<Record<number, number>>({})
const typingFriendUserId = ref<number | null>(null)
const typingIndicatorTimer = ref<number | null>(null)
const searchKeyword = ref('')
const userSearchResults = ref<UserSearchResult[]>([])
const messageSearchResults = ref<MessageSearchResult[]>([])
const searchingUsers = ref(false)
const searchingMessages = ref(false)
const searchTimer = ref<number | null>(null)

const specialCareFriends = computed(() => friends.value.filter((friend) => friend.specialCare))
const filteredFriends = computed(() => {
  const source = activeFriendGroup.value === 'special-care'
    ? specialCareFriends.value
    : activeFriendGroup.value === 'all'
      ? friends.value
      : friends.value.filter((friend) => friend.groupId === activeFriendGroup.value)
  return [...source].sort((left, right) => Number(right.specialCare) - Number(left.specialCare))
})
const hasSearchKeyword = computed(() => Boolean(searchKeyword.value.trim()))
const searchedFriends = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()
  if (!keyword) {
    return []
  }
  return friends.value.filter((friend) => {
    const fields = [friend.remark, friend.nickname, friend.username]
    return fields.some((field) => field?.toLowerCase().includes(keyword))
  })
})

function openFriendGroupDialog(group?: FriendGroup) {
  friendGroupForm.value = {
    id: group?.id ?? null,
    groupName: group?.groupName ?? '',
  }
  friendGroupDialogVisible.value = true
}

function openMoveGroup(friend: Friend) {
  moveGroupTarget.value = friend
  moveGroupId.value = friend.groupId ?? friendGroups.value[0]?.id ?? null
  moveGroupDialogVisible.value = true
}

function openFriendProfile(friend: Friend) {
  activeFriendProfile.value = friend
  friendProfileVisible.value = true
}

function closeFriendProfile() {
  friendProfileVisible.value = false
  activeFriendProfile.value = null
  typingFriendUserId.value = null
}

function openFriendMoments(friend: Friend) {
  closeFriendProfile()
  void router.push({ path: '/moments', query: { userId: String(friend.userId) } })
}

async function loadPrivateConversationMap() {
  const items = await unwrap<Conversation[]>(api.get('/api/conversations'))
  privateConversationMap.value = items
    .filter((conversation) => conversation.type === 'PRIVATE' && conversation.privatePeerUserId)
    .reduce<Record<number, number>>((map, conversation) => {
      map[conversation.privatePeerUserId as number] = conversation.id
      return map
    }, {})
}

async function refreshContactsShellData() {
  await refreshShellData()
  await loadPrivateConversationMap()
  if (hasSearchKeyword.value) {
    await Promise.all([runUserSearch(), runMessageSearch()])
  }
}

function formatUserRelationStatus(status: UserSearchResult['relationStatus']) {
  switch (status) {
    case 'FRIEND':
      return '已是好友'
    case 'OUTGOING_PENDING':
      return '已发送申请'
    case 'INCOMING_PENDING':
      return '对方已申请你'
    default:
      return '可添加'
  }
}

function canSendFriendRequest(result: UserSearchResult) {
  return result.relationStatus === 'NONE'
}

function syncActiveFriendProfile() {
  if (!activeFriendProfile.value) {
    return
  }
  const latest = friends.value.find((friend) => friend.userId === activeFriendProfile.value?.userId) ?? null
  if (!latest) {
    activeFriendProfile.value = null
    friendProfileVisible.value = false
    typingFriendUserId.value = null
    return
  }
  activeFriendProfile.value = latest
}

function handlePresenceEvent(event: WsEvent) {
  if (event.type !== 'PRESENCE_CHANGED') {
    return
  }
  const payload = event.payload as PresenceChangedPayload
  const nextStatus = payload.status
  friends.value = friends.value.map((friend) => {
    if (friend.userId !== payload.userId) {
      return friend
    }
    return {
      ...friend,
      status: nextStatus,
    }
  })
  if (activeFriendProfile.value?.userId === payload.userId) {
    activeFriendProfile.value = {
      ...activeFriendProfile.value,
      status: nextStatus,
    }
  }
}

function handleTypingEvent(event: WsEvent) {
  if (event.type !== 'TYPING') {
    return
  }
  const payload = event.payload as TypingPayload
  const matchingFriend = friends.value.find((friend) => privateConversationMap.value[friend.userId] === payload.conversationId)
  if (!matchingFriend || matchingFriend.userId === profile.value?.id) {
    return
  }
  if (!payload.typing) {
    if (typingFriendUserId.value === matchingFriend.userId) {
      typingFriendUserId.value = null
    }
    if (typingIndicatorTimer.value !== null) {
      window.clearTimeout(typingIndicatorTimer.value)
      typingIndicatorTimer.value = null
    }
    return
  }
  typingFriendUserId.value = matchingFriend.userId
  if (typingIndicatorTimer.value !== null) {
    window.clearTimeout(typingIndicatorTimer.value)
  }
  typingIndicatorTimer.value = window.setTimeout(() => {
    typingFriendUserId.value = null
    typingIndicatorTimer.value = null
  }, 1600)
}

function connectPresenceSocket() {
  if (!authStore.token) {
    return
  }
  socket.value?.disconnect()
  const nextSocket = createChatSocket(authStore.token)
  nextSocket.connect(() => {
    nextSocket.subscribePresence(handlePresenceEvent)
    nextSocket.subscribeUser(handleTypingEvent)
  })
  socket.value = nextSocket
}

async function saveFriendGroup() {
  const payload = { groupName: friendGroupForm.value.groupName.trim() }
  if (!payload.groupName) {
    ElMessage.warning('分组名称不能为空。')
    return
  }
  try {
    if (friendGroupForm.value.id) {
      await unwrap(api.patch(`/api/friends/groups/${friendGroupForm.value.id}`, payload))
    } else {
      await unwrap(api.post('/api/friends/groups', payload))
    }
    friendGroupDialogVisible.value = false
    await refreshContactsShellData()
    ElMessage.success('好友分组已保存。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '保存好友分组失败。'))
  }
}

async function deleteFriendGroup(group: FriendGroup) {
  await ElMessageBox.confirm(`确定删除好友分组“${group.groupName}”吗？`, '删除好友分组', { type: 'warning' })
  try {
    await unwrap(api.delete(`/api/friends/groups/${group.id}`))
    if (activeFriendGroup.value === group.id) {
      activeFriendGroup.value = 'all'
    }
    await refreshContactsShellData()
    ElMessage.success('好友分组已删除。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '删除好友分组失败。'))
  }
}

async function submitMoveGroup() {
  if (!moveGroupTarget.value || !moveGroupId.value) {
    return
  }
  try {
    await unwrap(api.patch(`/api/friends/${moveGroupTarget.value.friendshipId}/group`, { groupId: moveGroupId.value }))
    moveGroupDialogVisible.value = false
    await refreshContactsShellData()
    ElMessage.success('好友分组已更新。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '移动好友分组失败。'))
  }
}

async function editFriendRemark(friend: Friend) {
  const { value } = await ElMessageBox.prompt('请输入该好友的新备注。', '修改备注', {
    inputValue: friend.remark ?? '',
    confirmButtonText: '保存',
    cancelButtonText: '取消',
  })
  try {
    await unwrap(api.patch(`/api/friends/${friend.friendshipId}/remark`, { remark: value ?? '' }))
    await refreshContactsShellData()
    ElMessage.success('好友备注已更新。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '修改备注失败。'))
  }
}

async function toggleBlock(friend: Friend) {
  const endpoint = friend.blocked ? 'unblock' : 'block'
  try {
    await unwrap(api.post(`/api/friends/${friend.friendshipId}/${endpoint}`))
    await refreshContactsShellData()
    ElMessage.success(friend.blocked ? '已取消拉黑该好友。' : '已拉黑该好友。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '更新拉黑状态失败。'))
  }
}

async function toggleSpecialCare(friend: Friend) {
  const nextEnabled = !friend.specialCare
  try {
    await unwrap(api.patch(`/api/friends/${friend.friendshipId}/special-care`, { enabled: !friend.specialCare }))
    if (!privateConversationMap.value[friend.userId]) {
      await loadPrivateConversationMap()
    }
    friends.value = friends.value.map((item) => {
      if (item.friendshipId !== friend.friendshipId) {
        return item
      }
      return {
        ...item,
        specialCare: nextEnabled,
      }
    })
    syncSpecialCareUserIds(profile.value?.id, friends.value)
    if (activeFriendProfile.value?.friendshipId === friend.friendshipId) {
      activeFriendProfile.value = {
        ...activeFriendProfile.value,
        specialCare: nextEnabled,
      }
    }
    const conversationId = privateConversationMap.value[friend.userId]
    if (conversationId && nextEnabled) {
      const preferences = loadConversationTonePreferences(profile.value?.id)
      if (!preferences[conversationId]) {
        persistConversationTonePreferences(profile.value?.id, {
          ...preferences,
          [conversationId]: 'ganlu',
        })
        markSpecialCareToneDefaultConversation(profile.value?.id, conversationId)
      }
    }
    if (conversationId && !nextEnabled) {
      const autoDefaultIds = new Set(loadSpecialCareToneDefaultConversationIds(profile.value?.id))
      if (autoDefaultIds.has(conversationId)) {
        const preferences = { ...loadConversationTonePreferences(profile.value?.id) }
        if (preferences[conversationId] === 'ganlu') {
          delete preferences[conversationId]
          persistConversationTonePreferences(profile.value?.id, preferences)
        }
        unmarkSpecialCareToneDefaultConversation(profile.value?.id, conversationId)
      }
    }
    await refreshContactsShellData()
    ElMessage.success(friend.specialCare ? '已取消特别关心。' : '已设置为特别关心，默认提示音为甘露。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '更新特别关心失败。'))
  }
}

async function removeFriend(friend: Friend) {
  await ElMessageBox.confirm(`确定将 ${friend.nickname} 从好友列表中删除吗？`, '删除好友', { type: 'warning' })
  try {
    await unwrap(api.delete(`/api/friends/${friend.friendshipId}`))
    await refreshContactsShellData()
    ElMessage.success('好友已删除。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '删除好友失败。'))
  }
}

function clearSearchTimer() {
  if (searchTimer.value !== null) {
    window.clearTimeout(searchTimer.value)
    searchTimer.value = null
  }
}

async function runMessageSearch() {
  const keyword = searchKeyword.value.trim()
  if (!keyword) {
    messageSearchResults.value = []
    return
  }
  searchingMessages.value = true
  try {
    messageSearchResults.value = await unwrap<MessageSearchResult[]>(api.get('/api/messages/search', {
      params: { keyword, limit: 20 },
    }))
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '搜索聊天记录失败。'))
  } finally {
    searchingMessages.value = false
  }
}

async function runUserSearch() {
  const keyword = searchKeyword.value.trim()
  if (!keyword) {
    userSearchResults.value = []
    return
  }
  searchingUsers.value = true
  try {
    userSearchResults.value = await unwrap<UserSearchResult[]>(api.get('/api/users/search', {
      params: { keyword, limit: 20 },
    }))
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '搜索用户失败。'))
  } finally {
    searchingUsers.value = false
  }
}

async function sendFriendRequestToSearchUser(result: UserSearchResult) {
  if (!canSendFriendRequest(result)) {
    return
  }
  const { value } = await ElMessageBox.prompt(`给 ${result.nickname} 留一句验证消息。`, '发送好友申请', {
    inputValue: '你好，我想添加你为好友。',
    confirmButtonText: '发送申请',
    cancelButtonText: '取消',
  })
  try {
    await unwrap(api.post('/api/friends/requests', {
      targetUsername: result.username,
      verifyMessage: value ?? '你好，我想添加你为好友。',
    }))
    await refreshContactsShellData()
    ElMessage.success('好友申请已发送。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发送好友申请失败。'))
  }
}

async function openMessageSearchResult(result: MessageSearchResult) {
  await router.push({
    path: '/chat',
    query: {
      conversationId: String(result.conversationId),
      focusMessageId: String(result.messageId),
    },
  })
}

onMounted(() => {
  authStore.hydrate()
  void refreshContactsShellData()
  connectPresenceSocket()
})

watch(
  () => friends.value,
  () => {
    syncActiveFriendProfile()
  },
  { deep: true },
)

watch(friendProfileVisible, (visible) => {
  if (!visible) {
    activeFriendProfile.value = null
    typingFriendUserId.value = null
  }
})

watch(searchKeyword, (keyword) => {
  clearSearchTimer()
  if (!keyword.trim()) {
    userSearchResults.value = []
    messageSearchResults.value = []
    searchingUsers.value = false
    searchingMessages.value = false
    return
  }
  searchTimer.value = window.setTimeout(() => {
    void Promise.all([runUserSearch(), runMessageSearch()])
  }, 220)
})

onBeforeUnmount(() => {
  clearSearchTimer()
  if (typingIndicatorTimer.value !== null) {
    window.clearTimeout(typingIndicatorTimer.value)
    typingIndicatorTimer.value = null
  }
  socket.value?.disconnect()
  socket.value = null
})
</script>

<template>
  <AppShell
    :profile="profile"
    :request-count="requestBadgeCount()"
    :moment-notice-count="momentNoticeCount"
    :interaction-unread-count="interactionUnreadCount"
    @refresh="refreshContactsShellData"
    @logout="logout"
    @change-status="changePresenceStatus"
  >
    <div class="workspace">
      <section class="workspace-sidebar">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">联系人</p>
              <h2>好友分组</h2>
            </div>
            <el-button type="primary" plain size="small" @click="openFriendGroupDialog()">新建分组</el-button>
          </div>

          <div class="group-filter-list">
            <button
              class="group-filter group-filter-prominent"
              :class="{ active: activeFriendGroup === 'special-care' }"
              @click="activeFriendGroup = 'special-care'"
            >
              <div class="group-filter-copy">
                <span>特别关心</span>
                <small>默认提示音：甘露</small>
              </div>
              <strong class="special-care-count">{{ specialCareFriends.length }}</strong>
            </button>
            <button class="group-filter" :class="{ active: activeFriendGroup === 'all' }" @click="activeFriendGroup = 'all'">
              全部好友
            </button>
            <button
              v-for="group in friendGroups"
              :key="group.id"
              class="group-filter"
              :class="{ active: activeFriendGroup === group.id }"
              @click="activeFriendGroup = group.id"
            >
              <span>{{ group.groupName }}</span>
              <div class="group-filter-actions">
                <el-button text size="small" :icon="Edit" @click.stop="openFriendGroupDialog(group)" />
                <el-button text size="small" @click.stop="deleteFriendGroup(group)">删</el-button>
              </div>
            </button>
          </div>
        </div>
      </section>

      <section class="workspace-main">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">好友列表</p>
              <h2>{{ hasSearchKeyword ? '联系人与聊天记录搜索' : `${filteredFriends.length} 位联系人` }}</h2>
            </div>
            <el-input v-model="searchKeyword" :prefix-icon="Search" placeholder="搜索名字或聊天记录" clearable class="contacts-search-input" />
          </div>

          <div v-if="!hasSearchKeyword" class="contacts-guide-card">
            <strong>资料卡入口</strong>
            <span>点击好友头像，或点每一行右侧的“资料”，就能看到头像、昵称、签名、共同群数，并直接进入 TA 的朋友圈。</span>
          </div>

          <template v-if="hasSearchKeyword">
            <div class="contacts-search-layout">
              <section class="contacts-search-section">
                <header class="contacts-search-header">
                  <strong>我的联系人</strong>
                  <span>{{ searchedFriends.length }} 条</span>
                </header>
                <div v-if="searchedFriends.length" class="contact-list">
                  <div v-for="friend in searchedFriends" :key="friend.friendshipId" class="contact-row" :class="{ 'contact-row-special': friend.specialCare }">
                    <button class="contact-avatar contact-avatar-button" type="button" @click="openFriendProfile(friend)">
                      <img v-if="friend.avatarUrl" :src="resolveAssetUrl(friend.avatarUrl)" alt="friend avatar" class="avatar-image" />
                      <template v-else>{{ (friend.remark || friend.nickname).slice(0, 1) }}</template>
                    </button>
                    <div class="contact-copy">
                      <strong>
                        {{ friend.remark || friend.nickname }}
                        <i v-if="friend.specialCare" class="special-care-chip">特别关心</i>
                      </strong>
                      <p>@{{ friend.username }} · {{ friend.groupName || '未分组' }}</p>
                    </div>
                    <div class="contact-actions">
                      <el-button size="small" plain @click="openFriendProfile(friend)">资料</el-button>
                    </div>
                  </div>
                </div>
                <el-empty v-else description="没有找到匹配的联系人。" />
              </section>

              <section class="contacts-search-section">
                <header class="contacts-search-header">
                  <strong>全站用户</strong>
                  <span>{{ userSearchResults.length }} 条</span>
                </header>
                <div v-loading="searchingUsers" class="contact-list">
                  <div v-for="result in userSearchResults" :key="result.id" class="contact-row">
                    <div class="contact-avatar">
                      <img v-if="result.avatarUrl" :src="resolveAssetUrl(result.avatarUrl)" alt="user avatar" class="avatar-image" />
                      <template v-else>{{ result.nickname.slice(0, 1) }}</template>
                    </div>
                    <div class="contact-copy">
                      <strong>{{ result.nickname }}</strong>
                      <p>@{{ result.username }} · {{ formatUserRelationStatus(result.relationStatus) }}</p>
                      <p v-if="result.signature" class="contact-signature">{{ result.signature }}</p>
                      <span>共同群 {{ result.commonGroupCount }} 个</span>
                    </div>
                    <div class="contact-actions">
                      <el-button
                        size="small"
                        type="primary"
                        :plain="!canSendFriendRequest(result)"
                        :disabled="!canSendFriendRequest(result)"
                        @click="sendFriendRequestToSearchUser(result)"
                      >
                        {{ canSendFriendRequest(result) ? '加好友' : formatUserRelationStatus(result.relationStatus) }}
                      </el-button>
                    </div>
                  </div>
                  <el-empty v-if="!searchingUsers && !userSearchResults.length" description="没有找到匹配的用户。" />
                </div>
              </section>

              <section class="contacts-search-section">
                <header class="contacts-search-header">
                  <strong>聊天记录结果</strong>
                  <span>{{ messageSearchResults.length }} 条</span>
                </header>
                <div v-loading="searchingMessages" class="contacts-message-results">
                  <button
                    v-for="item in messageSearchResults"
                    :key="`${item.conversationId}-${item.messageId}`"
                    class="contacts-message-result"
                    type="button"
                    @click="openMessageSearchResult(item)"
                  >
                    <div class="contacts-message-result-header">
                      <strong>{{ item.conversationTitle }}</strong>
                      <span>{{ item.sendTime.replace('T', ' ').slice(0, 19) }}</span>
                    </div>
                    <p>{{ item.sender.nickname }}：{{ item.contentPreview }}</p>
                  </button>
                  <el-empty v-if="!searchingMessages && !messageSearchResults.length" description="没有找到匹配的聊天记录。" />
                </div>
              </section>
            </div>
          </template>

          <div v-else class="contact-list">
            <div v-for="friend in filteredFriends" :key="friend.friendshipId" class="contact-row" :class="{ 'contact-row-special': friend.specialCare }">
              <button class="contact-avatar contact-avatar-button" type="button" @click="openFriendProfile(friend)">
                <img v-if="friend.avatarUrl" :src="resolveAssetUrl(friend.avatarUrl)" alt="friend avatar" class="avatar-image" />
                <template v-else>{{ (friend.remark || friend.nickname).slice(0, 1) }}</template>
              </button>
              <div class="contact-copy">
                <strong>
                  {{ friend.remark || friend.nickname }}
                  <i v-if="friend.specialCare" class="special-care-chip">特别关心</i>
                  <span class="presence-pill" :class="`presence-pill-${statusIcon(friend.status)}`">
                    <i class="presence-dot" />
                    {{ formatUserStatus(friend.status) }}
                  </span>
                </strong>
                <p>@{{ friend.username }} · {{ friend.groupName || '未分组' }}</p>
                <p v-if="friend.signature" class="contact-signature">{{ friend.signature }}</p>
                <span v-if="friend.blocked">已拉黑</span>
              </div>
              <div class="contact-actions">
                <el-button size="small" plain @click="openFriendProfile(friend)">资料</el-button>
                <el-button size="small" type="warning" plain @click="toggleSpecialCare(friend)">
                  {{ friend.specialCare ? '取消特别关心' : '特别关心' }}
                </el-button>
                <el-button size="small" @click="editFriendRemark(friend)">备注</el-button>
                <el-button size="small" @click="openMoveGroup(friend)">移动</el-button>
                <el-button size="small" :type="friend.blocked ? 'success' : 'warning'" plain @click="toggleBlock(friend)">
                  {{ friend.blocked ? '取消拉黑' : '拉黑' }}
                </el-button>
                <el-button size="small" type="danger" plain @click="removeFriend(friend)">删除</el-button>
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>

    <el-dialog v-model="friendGroupDialogVisible" :title="friendGroupForm.id ? '重命名好友分组' : '创建好友分组'" width="420">
      <el-form label-position="top">
        <el-form-item label="分组名称">
          <el-input v-model="friendGroupForm.groupName" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="friendGroupDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveFriendGroup">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="moveGroupDialogVisible" title="移动好友到分组" width="420">
      <el-form label-position="top">
        <el-form-item label="好友">
          <el-input :model-value="moveGroupTarget?.nickname ?? ''" disabled />
        </el-form-item>
        <el-form-item label="目标分组">
          <el-select v-model="moveGroupId" placeholder="请选择分组">
            <el-option v-for="group in friendGroups" :key="group.id" :label="group.groupName" :value="group.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="moveGroupDialogVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!moveGroupId" @click="submitMoveGroup">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="friendProfileVisible" title="好友资料" width="460">
      <div v-if="activeFriendProfile" class="friend-profile-card">
        <div class="friend-profile-header">
          <div class="friend-profile-avatar">
            <img v-if="activeFriendProfile.avatarUrl" :src="resolveAssetUrl(activeFriendProfile.avatarUrl)" alt="friend profile avatar" class="avatar-image" />
            <template v-else>{{ (activeFriendProfile.remark || activeFriendProfile.nickname).slice(0, 1) }}</template>
          </div>
          <div class="friend-profile-copy">
            <strong>
              {{ activeFriendProfile.remark || activeFriendProfile.nickname }}
              <i v-if="activeFriendProfile.specialCare" class="special-care-chip">特别关心</i>
            </strong>
            <p>@{{ activeFriendProfile.username }}</p>
            <span class="presence-pill" :class="`presence-pill-${statusIcon(activeFriendProfile.status)}`">
              <i class="presence-dot" />
              {{ formatUserStatus(activeFriendProfile.status) }}
            </span>
          </div>
        </div>

          <div class="friend-profile-grid">
          <div v-if="typingFriendUserId === activeFriendProfile.userId" class="friend-profile-item friend-profile-item-highlight">
            <span>输入状态</span>
            <strong>正在输入...</strong>
          </div>
          <div class="friend-profile-item">
            <span>个性签名</span>
            <strong>{{ activeFriendProfile.signature || '这个好友还没有填写签名。' }}</strong>
          </div>
          <div class="friend-profile-item">
            <span>共同群数</span>
            <strong>{{ activeFriendProfile.commonGroupCount ?? 0 }} 个</strong>
          </div>
          <div class="friend-profile-item">
            <span>好友分组</span>
            <strong>{{ activeFriendProfile.groupName || '未分组' }}</strong>
          </div>
          <div class="friend-profile-item">
            <span>特别关心</span>
            <strong>
              <button class="friend-profile-link-button" type="button" @click="toggleSpecialCare(activeFriendProfile)">
                {{ activeFriendProfile.specialCare ? '已开启，点此取消' : '点此设为特别关心' }}
              </button>
            </strong>
          </div>
          <div class="friend-profile-item">
            <span>朋友圈</span>
            <strong>
              <button class="friend-profile-link-button" type="button" @click="openFriendMoments(activeFriendProfile)">只看 TA 本人发布的朋友圈</button>
            </strong>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="closeFriendProfile">关闭</el-button>
      </template>
    </el-dialog>
  </AppShell>
</template>
