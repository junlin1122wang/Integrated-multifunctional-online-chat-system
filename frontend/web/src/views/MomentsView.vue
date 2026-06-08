<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import AppShell from '../components/AppShell.vue'
import MomentCard from '../components/MomentCard.vue'
import MomentComposer from '../components/MomentComposer.vue'
import { useShellData } from '../composables/useShellData'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import type {
  FileUpload,
  MomentAudienceMode,
  MomentDraft,
  MomentPost,
  MomentVisibilityWindow,
} from '../types'

const {
  profile,
  friends,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  changePresenceStatus,
  logout,
} = useShellData()
const route = useRoute()
const router = useRouter()

const feed = ref<MomentPost[]>([])
const profileFeed = ref<MomentPost[]>([])
const loading = ref(false)
const uploading = ref(false)
const savingDraft = ref(false)
const updatingVisibility = ref(false)
const currentProfileUserId = ref<number | null>(null)
const draftUpdatedAt = ref<string | null>(null)
const savedDraft = ref<MomentDraft | null>(null)
const draftReady = ref(false)
const focusedPostId = ref<number | null>(null)
const composer = reactive({
  content: '',
  images: [] as string[],
  audienceMode: 'ALL_FRIENDS' as MomentAudienceMode,
  audienceUserIds: [] as number[],
})
const commentDrafts = reactive<Record<number, string>>({})

const visibilityOptions: Array<{ label: string, value: MomentVisibilityWindow }> = [
  { label: '全部可见', value: 'ALL' },
  { label: '三天可见', value: 'THREE_DAYS' },
  { label: '一个月可见', value: 'ONE_MONTH' },
  { label: '半年可见', value: 'SIX_MONTHS' },
  { label: '私密', value: 'PRIVATE' },
]

const viewingOwnMoments = computed(() => currentProfileUserId.value === profile.value?.id)
const profileEmptyStateText = computed(() =>
  viewingOwnMoments.value ? '你还没有发布过朋友圈。' : '对方尚未发布过朋友圈',
)
const composerSnapshot = computed(() => JSON.stringify({
  content: composer.content,
  images: [...composer.images],
  audienceMode: composer.audienceMode,
  audienceUserIds: [...composer.audienceUserIds].sort((left, right) => left - right),
}))
const savedDraftSnapshot = computed(() => JSON.stringify({
  content: savedDraft.value?.content || '',
  images: [...(savedDraft.value?.imageUrls || [])],
  audienceMode: savedDraft.value?.audienceMode || 'ALL_FRIENDS',
  audienceUserIds: [...(savedDraft.value?.audienceUserIds || [])].sort((left, right) => left - right),
}))
const hasUnsavedDraftChanges = computed(() => draftReady.value && composerSnapshot.value !== savedDraftSnapshot.value)
const currentVisibilityWindow = computed<MomentVisibilityWindow>(() => profile.value?.momentVisibilityWindow || 'ALL')
const currentVisibilityLabel = computed(() =>
  visibilityOptions.find((item) => item.value === currentVisibilityWindow.value)?.label || '全部可见',
)

function resolveRouteUserId() {
  const raw = Array.isArray(route.query.userId) ? route.query.userId[0] : route.query.userId
  const parsed = Number(raw || 0)
  return parsed > 0 ? parsed : null
}

function resolveRouteFocusPostId() {
  const raw = Array.isArray(route.query.focusPostId) ? route.query.focusPostId[0] : route.query.focusPostId
  const parsed = Number(raw || 0)
  return parsed > 0 ? parsed : null
}

function applyComposerState(source?: {
  content?: string | null
  imageUrls?: string[] | null
  audienceMode?: MomentAudienceMode | null
  audienceUserIds?: number[] | null
} | null) {
  composer.content = source?.content || ''
  composer.images = [...(source?.imageUrls || [])]
  composer.audienceMode = source?.audienceMode || 'ALL_FRIENDS'
  composer.audienceUserIds = [...(source?.audienceUserIds || [])]
}

function rememberSavedDraft(nextDraft: MomentDraft | null) {
  savedDraft.value = nextDraft
    ? {
        content: nextDraft.content,
        imageUrls: [...nextDraft.imageUrls],
        audienceMode: nextDraft.audienceMode,
        audienceUserIds: [...nextDraft.audienceUserIds],
        updatedAt: nextDraft.updatedAt,
      }
    : null
  draftUpdatedAt.value = nextDraft?.updatedAt ?? null
}

function restoreComposerToSavedDraft() {
  applyComposerState(savedDraft.value)
}

function handleBeforeUnload(event: BeforeUnloadEvent) {
  if (!hasUnsavedDraftChanges.value) {
    return
  }
  event.preventDefault()
  event.returnValue = ''
}

async function loadDraft() {
  try {
    const draft = await unwrap<MomentDraft | null>(api.get('/api/moments/draft'))
    rememberSavedDraft(draft)
    restoreComposerToSavedDraft()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载朋友圈草稿失败。'))
  } finally {
    draftReady.value = true
  }
}

async function loadProfileFeed(userId: number) {
  currentProfileUserId.value = userId
  profileFeed.value = await unwrap<MomentPost[]>(api.get(`/api/moments/users/${userId}`))
}

async function syncProfileFeedFromRoute() {
  const preferredUserId = resolveRouteUserId() ?? profile.value?.id ?? null
  if (!preferredUserId) {
    profileFeed.value = []
    currentProfileUserId.value = null
    return
  }
  await loadProfileFeed(preferredUserId)
}

async function loadFeed() {
  loading.value = true
  try {
    feed.value = await unwrap<MomentPost[]>(api.get('/api/moments/feed'))
    await syncProfileFeedFromRoute()
    await focusMomentFromRoute()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载朋友圈失败。'))
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  window.addEventListener('beforeunload', handleBeforeUnload)
  void Promise.all([loadFeed(), loadDraft()])
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload)
})

watch(profile, (nextProfile) => {
  if (nextProfile?.id && currentProfileUserId.value === null) {
    void loadFeed()
  }
})

watch(
  () => route.query.userId,
  () => {
    if (profile.value?.id) {
      void (async () => {
        await syncProfileFeedFromRoute()
        await focusMomentFromRoute()
      })()
    }
  },
)

watch(
  () => route.query.focusPostId,
  () => {
    if (resolveRouteFocusPostId()) {
      void focusMomentFromRoute()
    }
  },
)

onBeforeRouteLeave(async () => {
  if (!hasUnsavedDraftChanges.value) {
    return true
  }
  try {
    await ElMessageBox.confirm('当前朋友圈内容还未发布，是否存入草稿？', '保存草稿', {
      confirmButtonText: '存入草稿',
      cancelButtonText: '不保存',
      distinguishCancelAndClose: true,
      closeOnClickModal: false,
      closeOnPressEscape: false,
      type: 'warning',
    })
    return await saveDraft(false)
  } catch (error) {
    if (error === 'cancel') {
      restoreComposerToSavedDraft()
      return true
    }
    return false
  }
})

async function uploadMomentImages(event: Event) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? []).slice(0, 9 - composer.images.length)
  if (!files.length) {
    return
  }
  uploading.value = true
  try {
    for (const file of files) {
      const formData = new FormData()
      formData.append('file', file)
      formData.append('contentType', 'IMAGE')
      const upload = await unwrap<FileUpload>(api.post('/api/files/upload', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
      }))
      composer.images.push(upload.accessUrl)
    }
    ElMessage.success('图片上传成功。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '上传动态图片失败。'))
  } finally {
    uploading.value = false
    input.value = ''
  }
}

function removeMomentImage(imageUrl: string) {
  composer.images = composer.images.filter((item) => item !== imageUrl)
}

async function submitMoment() {
  if (!composer.content.trim()) {
    ElMessage.warning('请先输入动态内容。')
    return
  }
  try {
    await unwrap(api.post('/api/moments', {
      content: composer.content.trim(),
      imageUrls: composer.images,
      audienceMode: composer.audienceMode,
      audienceUserIds: composer.audienceUserIds,
    }))
    applyComposerState()
    rememberSavedDraft(null)
    await loadFeed()
    ElMessage.success('动态已发布。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发布动态失败。'))
  }
}

async function saveDraft(showSuccess = true) {
  if (!composer.content.trim() && !composer.images.length) {
    try {
      await clearDraft(showSuccess)
      return true
    } catch {
      return false
    }
  }
  savingDraft.value = true
  try {
    const draft = await unwrap<MomentDraft>(api.put('/api/moments/draft', {
      content: composer.content,
      imageUrls: composer.images,
      audienceMode: composer.audienceMode,
      audienceUserIds: composer.audienceUserIds,
    }))
    rememberSavedDraft(draft)
    restoreComposerToSavedDraft()
    if (showSuccess) {
      ElMessage.success('草稿已保存。')
    }
    return true
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '保存草稿失败。'))
    return false
  } finally {
    savingDraft.value = false
  }
}

async function clearDraft(showSuccess = true) {
  await unwrap(api.delete('/api/moments/draft'))
  rememberSavedDraft(null)
  applyComposerState()
  if (showSuccess) {
    ElMessage.success('草稿已清空。')
  }
}

async function updateMomentVisibility(window: MomentVisibilityWindow) {
  if (!profile.value) {
    return
  }
  updatingVisibility.value = true
  try {
    await unwrap(api.patch('/api/users/me', { momentVisibilityWindow: window }))
    await refreshShellData()
    await loadFeed()
    ElMessage.success('朋友圈可见范围已更新。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '更新朋友圈可见范围失败。'))
  } finally {
    updatingVisibility.value = false
  }
}

async function likeMoment(postId: number) {
  try {
    await unwrap(api.post(`/api/moments/${postId}/likes`))
    await loadFeed()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '点赞失败。'))
  }
}

async function unlikeMoment(postId: number) {
  try {
    await unwrap(api.delete(`/api/moments/${postId}/likes`))
    await loadFeed()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '取消点赞失败。'))
  }
}

async function submitComment(postId: number) {
  const content = (commentDrafts[postId] || '').trim()
  if (!content) {
    ElMessage.warning('评论内容不能为空。')
    return
  }
  try {
    await unwrap(api.post(`/api/moments/${postId}/comments`, { content }))
    commentDrafts[postId] = ''
    await loadFeed()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发表评论失败。'))
  }
}

async function deleteComment(postId: number, commentId: number) {
  try {
    await unwrap(api.delete(`/api/moments/${postId}/comments/${commentId}`))
    await loadFeed()
    ElMessage.success('评论已删除。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '删除评论失败。'))
  }
}

async function deleteMoment(postId: number) {
  try {
    await unwrap(api.delete(`/api/moments/${postId}`))
    await loadFeed()
    ElMessage.success('动态已删除。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '删除动态失败。'))
  }
}

async function toggleMomentPin(postId: number, nextPinned: boolean) {
  try {
    await unwrap(api.patch(`/api/moments/${postId}/pin`, { pinned: nextPinned }))
    await loadFeed()
    ElMessage.success(nextPinned ? '动态已置顶。' : '已取消置顶。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '更新置顶状态失败。'))
  }
}

async function refreshPage() {
  await refreshShellData()
  await loadFeed()
}

async function viewAuthorMoments(userId: number) {
  try {
    await router.push({ path: '/moments', query: { userId: String(userId) } })
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载用户动态失败。'))
  }
}

async function backToMyMoments() {
  if (!profile.value?.id) {
    return
  }
  await router.push({ path: '/moments', query: { focusPostId: undefined } })
}

function isFocusedMoment(postId: number) {
  return focusedPostId.value === postId
}

function clearFocusedPostRouteQuery() {
  if (!route.query.focusPostId) {
    return
  }
  void router.replace({
    query: {
      ...route.query,
      focusPostId: undefined,
    },
  })
}

async function focusMomentFromRoute() {
  const postId = resolveRouteFocusPostId()
  if (!postId) {
    focusedPostId.value = null
    return
  }
  focusedPostId.value = postId
  await nextTick()
  const preferredScope = resolveRouteUserId() ? 'profile' : 'feed'
  const target = document.querySelector<HTMLElement>(`[data-moment-id="${postId}"][data-moment-scope="${preferredScope}"]`)
    ?? document.querySelector<HTMLElement>(`[data-moment-id="${postId}"]`)
  target?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  clearFocusedPostRouteQuery()
  window.setTimeout(() => {
    if (focusedPostId.value === postId) {
      focusedPostId.value = null
    }
  }, 2600)
}
</script>

<template>
  <AppShell
    :profile="profile"
    :request-count="requestBadgeCount()"
    :moment-notice-count="momentNoticeCount"
    :interaction-unread-count="interactionUnreadCount"
    @refresh="refreshPage"
    @logout="logout"
    @change-status="changePresenceStatus"
  >
    <div class="workspace moments-layout">
      <section class="workspace-sidebar">
        <MomentComposer
          v-model:content="composer.content"
          :images="composer.images"
          :uploading="uploading || savingDraft"
          :audience-mode="composer.audienceMode"
          :audience-user-ids="composer.audienceUserIds"
          :friends="friends"
          :draft-updated-at="draftUpdatedAt"
          @update:audience-mode="composer.audienceMode = $event"
          @update:audience-user-ids="composer.audienceUserIds = $event"
          @upload="uploadMomentImages"
          @remove-image="removeMomentImage"
          @save-draft="saveDraft()"
          @clear-draft="clearDraft()"
          @submit="submitMoment"
        />
      </section>

      <section class="workspace-main">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">朋友圈</p>
              <h2>好友动态</h2>
            </div>
          </div>

          <div v-loading="loading" class="moment-feed">
            <MomentCard
              v-for="moment in feed"
              :key="moment.id"
              :data-moment-id="moment.id"
              data-moment-scope="feed"
              :class="{ 'moment-card-focused': isFocusedMoment(moment.id) }"
              :moment="moment"
              :comment-draft="commentDrafts[moment.id] || ''"
              @update:comment-draft="commentDrafts[moment.id] = $event"
              @like="likeMoment"
              @unlike="unlikeMoment"
              @submit-comment="submitComment"
              @delete-comment="deleteComment"
              @toggle-pin="toggleMomentPin"
              @delete="deleteMoment"
              @view-author="viewAuthorMoments"
            />
          </div>
        </div>
      </section>

      <section class="workspace-detail">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">个人主页</p>
              <h2>{{ viewingOwnMoments ? '我的动态' : 'TA 发布的动态' }}</h2>
              <p v-if="viewingOwnMoments" class="muted">当前可见范围：{{ currentVisibilityLabel }}</p>
            </div>
            <div class="moments-profile-actions">
              <el-select
                v-if="viewingOwnMoments"
                :model-value="currentVisibilityWindow"
                :disabled="updatingVisibility"
                placeholder="朋友圈可见范围"
                @change="updateMomentVisibility($event as MomentVisibilityWindow)"
              >
                <el-option
                  v-for="option in visibilityOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
              <el-button v-if="!viewingOwnMoments && profile?.id" plain @click="backToMyMoments">回到我的朋友圈</el-button>
            </div>
          </div>

          <div class="moment-feed profile-feed">
            <MomentCard
              v-for="moment in profileFeed"
              :key="moment.id"
              :data-moment-id="moment.id"
              data-moment-scope="profile"
              :class="{ 'moment-card-focused': isFocusedMoment(moment.id) }"
              :moment="moment"
              :comment-draft="commentDrafts[moment.id] || ''"
              @update:comment-draft="commentDrafts[moment.id] = $event"
              @like="likeMoment"
              @unlike="unlikeMoment"
              @submit-comment="submitComment"
              @delete-comment="deleteComment"
              @toggle-pin="toggleMomentPin"
              @delete="deleteMoment"
              @view-author="viewAuthorMoments"
            />
            <el-empty v-if="!profileFeed.length" :description="profileEmptyStateText" />
          </div>
        </div>
      </section>
    </div>
  </AppShell>
</template>
