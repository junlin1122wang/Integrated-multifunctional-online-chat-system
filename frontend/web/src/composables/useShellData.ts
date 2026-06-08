import { ElMessage } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { syncSpecialCareUserIds } from '../lib/notificationPreferences'
import { useAuthStore } from '../stores/auth'
import type { AuthUser, Friend, FriendGroup, FriendRequest, GroupJoinRequest, MomentInteraction, UserPresenceStatus } from '../types'

export function useShellData() {
  const router = useRouter()
  const authStore = useAuthStore()

  const loading = ref(false)
  const profile = computed(() => authStore.user)
  const friends = ref<Friend[]>([])
  const friendGroups = ref<FriendGroup[]>([])
  const friendRequests = ref<FriendRequest[]>([])
  const groupJoinRequests = ref<GroupJoinRequest[]>([])
  const momentNoticeCount = ref(0)
  const interactionUnreadCount = ref(0)
  const specialCareFriendIds = computed(() => friends.value.filter((item) => item.specialCare).map((item) => item.userId))

  function formatUserStatus(status?: string | null) {
    switch (status) {
      case 'ONLINE':
        return '在线'
      case 'BUSY':
        return '忙碌'
      case 'AWAY':
        return '离开'
      case 'INVISIBLE':
        return '隐身'
      case 'Q_ME':
        return 'Q我吧'
      case 'DO_NOT_DISTURB':
        return '勿扰'
      case 'OFFLINE':
        return '离线'
      case 'DISABLED':
        return '已禁用'
      default:
        return status || '未知'
    }
  }

  function statusLabel(status?: string | null) {
    return formatUserStatus(status)
  }

  function statusIcon(status?: string | null) {
    switch (status) {
      case 'ONLINE':
        return 'online'
      case 'BUSY':
        return 'busy'
      case 'AWAY':
        return 'away'
      case 'INVISIBLE':
        return 'invisible'
      case 'Q_ME':
        return 'q-me'
      case 'DO_NOT_DISTURB':
        return 'dnd'
      case 'OFFLINE':
        return 'offline'
      case 'DISABLED':
        return 'disabled'
      default:
        return 'offline'
    }
  }

  function requestBadgeCount() {
    return friendRequests.value.filter((item) => item.status === 'PENDING').length
      + groupJoinRequests.value.filter((item) => item.status === 'PENDING').length
  }

  async function loadProfile() {
    const data = await unwrap<AuthUser>(api.get('/api/users/me'))
    authStore.setUser(data)
    const rememberedStatus = localStorage.getItem(`im-user-status:${data.id}`) as UserPresenceStatus | null
    if (rememberedStatus && rememberedStatus !== data.status && rememberedStatus !== 'OFFLINE' && rememberedStatus !== 'DISABLED') {
      await changePresenceStatus(rememberedStatus, false)
    }
  }

  async function loadFriends() {
    friends.value = await unwrap<Friend[]>(api.get('/api/friends'))
    syncSpecialCareUserIds(authStore.user?.id, friends.value)
  }

  async function loadFriendGroups() {
    friendGroups.value = await unwrap<FriendGroup[]>(api.get('/api/friends/groups'))
  }

  async function loadFriendRequests() {
    friendRequests.value = await unwrap<FriendRequest[]>(api.get('/api/friends/requests'))
  }

  async function loadGroupJoinRequests() {
    groupJoinRequests.value = await unwrap<GroupJoinRequest[]>(api.get('/api/groups/join-requests/incoming')).catch(() => [])
  }

  async function loadInteractionUnreadCount() {
    if (!authStore.user?.id) {
      interactionUnreadCount.value = 0
      momentNoticeCount.value = 0
      return
    }
    const interactions = await unwrap<MomentInteraction[]>(api.get('/api/moments/interactions'))
    const unreadCount = interactions.filter((item) => !item.read).length
    interactionUnreadCount.value = unreadCount
    momentNoticeCount.value = unreadCount
  }

  async function markMomentsSeen() {
    if (!authStore.user?.id) {
      return
    }
    await unwrap(api.post('/api/moments/interactions/read'))
    interactionUnreadCount.value = 0
    momentNoticeCount.value = 0
  }

  async function markMomentPostsSeen() {
    await markMomentsSeen()
  }

  async function refreshShellData() {
    if (!authStore.token) {
      await router.push('/login')
      return
    }
    loading.value = true
    try {
      await Promise.all([
        loadProfile(),
        loadFriends(),
        loadFriendGroups(),
        loadFriendRequests(),
        loadGroupJoinRequests(),
      ])
      syncSpecialCareUserIds(authStore.user?.id, friends.value)
      await loadInteractionUnreadCount()
    } catch (error) {
      ElMessage.error(extractErrorMessage(error, '加载页面数据失败。'))
    } finally {
      loading.value = false
    }
  }

  async function changePresenceStatus(status: UserPresenceStatus, showToast = true) {
    const data = await unwrap<AuthUser>(api.patch('/api/users/me', { status }))
    authStore.setUser(data)
    localStorage.setItem(`im-user-status:${data.id}`, status)
    if (showToast) {
      ElMessage.success(`状态已切换为${statusLabel(status)}。`)
    }
    await loadFriends()
  }

  function logout() {
    authStore.logout()
    void router.push('/login')
  }

  onMounted(() => {
    authStore.hydrate()
    void refreshShellData()
  })

  return {
    loading,
    profile,
    friends,
    friendGroups,
    friendRequests,
    groupJoinRequests,
    specialCareFriendIds,
    momentNoticeCount,
    interactionUnreadCount,
    refreshShellData,
    requestBadgeCount,
    markMomentsSeen,
    markMomentPostsSeen,
    changePresenceStatus,
    formatUserStatus,
    statusLabel,
    statusIcon,
    logout,
  }
}
