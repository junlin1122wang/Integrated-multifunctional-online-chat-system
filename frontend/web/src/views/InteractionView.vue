<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppShell from '../components/AppShell.vue'
import { useShellData } from '../composables/useShellData'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { formatServerTime } from '../lib/time'
import type { MomentInteraction } from '../types'
import { ElMessage } from 'element-plus'

const {
  profile,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  markMomentsSeen,
  changePresenceStatus,
  logout,
} = useShellData()

const router = useRouter()
const loading = ref(false)
const interactions = ref<MomentInteraction[]>([])

const unreadCountText = computed(() => `${interactions.value.filter((item) => !item.read).length} 条未读互动`)

function interactionTitle(item: MomentInteraction) {
  return item.type === 'COMMENT' ? '评论了你的朋友圈' : '赞了你的朋友圈'
}

async function loadInteractions() {
  loading.value = true
  try {
    interactions.value = await unwrap<MomentInteraction[]>(api.get('/api/moments/interactions'))
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载互动列表失败。'))
  } finally {
    loading.value = false
  }
}

async function markAllRead() {
  try {
    await markMomentsSeen()
    await loadInteractions()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '标记互动已读失败。'))
  }
}

async function openMoments() {
  await router.push('/moments')
}

async function openInteraction(item: MomentInteraction) {
  if (!profile.value?.id) {
    return
  }
  await router.push({
    path: '/moments',
    query: {
      userId: String(profile.value.id),
      focusPostId: String(item.postId),
    },
  })
}

onMounted(async () => {
  await loadInteractions()
})
</script>

<template>
  <AppShell
    :profile="profile"
    :request-count="requestBadgeCount()"
    :moment-notice-count="momentNoticeCount"
    :interaction-unread-count="interactionUnreadCount"
    @refresh="refreshShellData"
    @logout="logout"
    @change-status="changePresenceStatus"
  >
    <div class="workspace single-column">
      <section class="workspace-main wide">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">互动通知</p>
              <h2>朋友圈互动</h2>
              <p class="muted">{{ unreadCountText }}</p>
            </div>
            <div class="moments-profile-actions">
              <el-button plain :disabled="!interactions.length" @click="markAllRead">全部已读</el-button>
              <el-button type="primary" @click="openMoments">前往朋友圈</el-button>
            </div>
          </div>

          <div v-loading="loading" class="favorites-list">
            <article
              v-for="item in interactions"
              :key="item.interactionId"
              class="favorite-card interaction-card"
              :class="{ unread: !item.read }"
              tabindex="0"
              @click="openInteraction(item)"
              @keydown.enter.prevent="openInteraction(item)"
              @keydown.space.prevent="openInteraction(item)"
            >
              <header class="favorite-card-header">
                <div>
                  <strong>{{ item.actor.nickname }}</strong>
                  <span>{{ interactionTitle(item) }}</span>
                </div>
                <div class="favorite-card-meta">
                  <em>{{ item.type === 'COMMENT' ? '评论' : '点赞' }}</em>
                  <span>{{ formatServerTime(item.createdAt, 'YYYY-MM-DD HH:mm:ss') }}</span>
                </div>
              </header>
              <p class="favorite-text">{{ item.postPreview }}</p>
              <p v-if="item.commentContent" class="interaction-comment">“{{ item.commentContent }}”</p>
              <div class="interaction-card-actions">
                <el-button text type="primary" @click.stop="openInteraction(item)">查看对应动态</el-button>
              </div>
            </article>
            <el-empty v-if="!interactions.length" description="还没有新的朋友圈互动。" />
          </div>
        </div>
      </section>
    </div>
  </AppShell>
</template>
