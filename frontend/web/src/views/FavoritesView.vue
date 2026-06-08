<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, ref, watch } from 'vue'
import AppShell from '../components/AppShell.vue'
import { useShellData } from '../composables/useShellData'
import { resolveAssetUrl } from '../lib/assets'
import { listFavoriteMessages, removeFavoriteMessage, type FavoriteMessageRecord } from '../lib/messageCollections'
import { formatServerTime } from '../lib/time'

const {
  profile,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  changePresenceStatus,
  logout,
} = useShellData()

const favorites = ref<FavoriteMessageRecord[]>([])

const favoriteCountText = computed(() => `${favorites.value.length} 条已收藏消息`)

watch(
  () => profile.value?.id,
  (userId) => {
    favorites.value = userId ? listFavoriteMessages(userId) : []
  },
  { immediate: true },
)

function renderMessageKind(item: FavoriteMessageRecord) {
  switch (item.contentType) {
    case 'IMAGE':
      return '图片消息'
    case 'AUDIO':
      return '语音消息'
    case 'FILE':
      return '文件消息'
    case 'EMOJI':
      return '表情消息'
    case 'RECALL':
      return '撤回提示'
    default:
      return '文字消息'
  }
}

function exportFavorites() {
  const payload = JSON.stringify(favorites.value, null, 2)
  const blob = new Blob([payload], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = 'favorite-messages.json'
  anchor.click()
  URL.revokeObjectURL(url)
}

function removeFavorite(item: FavoriteMessageRecord) {
  if (!profile.value?.id) {
    return
  }
  removeFavoriteMessage(profile.value.id, item.key)
  favorites.value = listFavoriteMessages(profile.value.id)
  ElMessage.success('已取消收藏。')
}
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
              <p class="workspace-kicker">收藏</p>
              <h2>已收藏消息</h2>
              <p class="muted">{{ favoriteCountText }}</p>
            </div>
            <el-button plain :disabled="!favorites.length" @click="exportFavorites">导出收藏</el-button>
          </div>

          <div v-if="favorites.length" class="favorites-list">
            <article v-for="item in favorites" :key="item.key" class="favorite-card">
              <header class="favorite-card-header">
                <div>
                  <strong>{{ item.sender.nickname }}</strong>
                  <span>{{ item.conversationTitle }}</span>
                </div>
                <div class="favorite-card-meta">
                  <em>{{ renderMessageKind(item) }}</em>
                  <span>{{ formatServerTime(item.sendTime, 'YYYY-MM-DD HH:mm:ss') }}</span>
                  <button class="favorite-remove-button" type="button" @click="removeFavorite(item)">取消收藏</button>
                </div>
              </header>

              <img
                v-if="item.contentType === 'IMAGE'"
                :src="resolveAssetUrl(item.content)"
                alt="favorite image"
                class="favorite-image"
              />
              <audio
                v-else-if="item.contentType === 'AUDIO'"
                :src="resolveAssetUrl(item.content)"
                controls
                class="audio-message"
              />
              <a
                v-else-if="item.contentType === 'FILE'"
                :href="resolveAssetUrl(item.content)"
                target="_blank"
                rel="noreferrer"
                class="file-message"
              >
                下载原始文件
              </a>
              <p v-else class="favorite-text">{{ item.content }}</p>
            </article>
          </div>

          <el-empty v-else description="还没有收藏任何消息。" />
        </div>
      </section>
    </div>
  </AppShell>
</template>
