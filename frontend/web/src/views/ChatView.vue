<script setup lang="ts">
import {
  ArrowDown,
  ArrowUp,
  Calendar,
  ChatDotRound,
  CollectionTag,
  Delete,
  FolderAdd,
  Microphone,
  Plus,
  Promotion,
  Search,
  Upload,
  UserFilled,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import dayjs from 'dayjs'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch, type ComponentPublicInstance } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppShell from '../components/AppShell.vue'
import UserHoverCard from '../components/UserHoverCard.vue'
import {
  requestDesktopNotificationPermission,
  showDesktopNotification,
  updateUnreadAttention,
} from '../lib/attention'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { resolveAssetUrl } from '../lib/assets'
import {
  loadConversationTonePreferences as readConversationTonePreferences,
  loadSpecialCareToneDefaultConversationIds,
  persistConversationTonePreferences as writeConversationTonePreferences,
  playNotificationTone,
  resolveConversationAlertTone,
  unmarkSpecialCareToneDefaultConversation,
  syncSpecialCareUserIds,
} from '../lib/notificationPreferences'
import {
  addFavoriteMessage,
  addStickerPackItem,
  buildFavoriteMessageKey,
  listFavoriteMessages,
  listStickerPackItems,
  removeStickerPackItem,
  toggleFavoriteMessage,
  type StickerPackItem,
} from '../lib/messageCollections'
import { clearPendingCallInvite, readPendingCallInvite, savePendingCallInvite } from '../lib/callInbox'
import { formatServerTime, isServerTimeAfter, parseServerTime } from '../lib/time'
import { createChatSocket, type ChatSocket } from '../lib/ws'
import { useAuthStore } from '../stores/auth'
import type {
  AuthUser,
  CallType,
  CallEndedPayload,
  CallInvitePayload,
  CallResponsePayload,
  CallSignalPayload,
  ConversationAlertTone,
  ContentType,
  Conversation,
  FileUpload,
  Friend,
  FriendRequest,
  GroupCheckInSummary,
  GroupJoinRequest,
  GroupChatSummaryDetail,
  GroupChatSummaryListItem,
  GroupEssenceRow,
  GroupMember,
  GroupPoll,
  GroupSummary,
  Message,
  MessageDeliveryPayload,
  MessageEnvelope,
  MessageReadPayload,
  MessageRecalledPayload,
  PresenceChangedPayload,
  ConversationDraft,
  MomentInteraction,
  RedPacketDetail,
  TypingPayload,
  UserPresenceStatus,
  WalletProfile,
  WsEvent,
} from '../types'

const MAX_UPLOAD_SIZE = 10 * 1024 * 1024
const RECORD_LIMIT_MS = 60_000
const LOCAL_CONVERSATION_DRAFT_STORAGE_PREFIX = 'im-conversation-drafts'
const CALL_NO_RESPONSE_FALLBACK_MS = 10_500

type ExportFormat = 'txt' | 'json' | 'html'
type ForwardDialogMode = 'single' | 'merge' | 'sequential'
type CollapsibleGroupPanelKey = 'notice' | 'checkin' | 'polls' | 'essence'
type UserProfileSummary = {
  userId: number
  username: string
  nickname: string
  avatarUrl?: string | null
  signature?: string | null
  statusLabel?: string | null
  statusTone?: string | null
  groupRoleLabel?: string | null
  commonGroupCount?: number | null
  isFriend: boolean
}

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()

const conversations = ref<Conversation[]>([])
const messages = ref<Message[]>([])
const friends = ref<Friend[]>([])
const friendRequests = ref<FriendRequest[]>([])
const incomingGroupJoinRequests = ref<GroupJoinRequest[]>([])
const currentGroupJoinRequests = ref<GroupJoinRequest[]>([])
const groupMembers = ref<GroupMember[]>([])

const selectedConversationId = ref<number | null>(null)
const selectedMentions = ref<number[]>([])
const socketReady = ref(false)
const socket = ref<ChatSocket | null>(null)
const conversationSubscriptions = new Map<number, { unsubscribe: () => void }>()

const profileDialogVisible = ref(false)
const addFriendVisible = ref(false)
const groupDialogVisible = ref(false)
const groupMembersDialogVisible = ref(false)
const groupNoticeDialogVisible = ref(false)
const groupPollDialogVisible = ref(false)
const groupPollVoteDialogVisible = ref(false)
const groupEssenceDialogVisible = ref(false)
const groupSummaryDialogVisible = ref(false)
const userProfileDialogVisible = ref(false)

const loadingHistory = ref(false)
const loadingSidebar = ref(false)
const savingGroupNotice = ref(false)
const importingHistory = ref(false)
const recording = ref(false)
const mediaRecorder = ref<MediaRecorder | null>(null)
const recordChunks = ref<Blob[]>([])
const recordStartedAt = ref(0)
const recordStopTimer = ref<number | null>(null)
const isDragOver = ref(false)

const historyKeyword = ref('')
const historyRange = ref<Date[]>([])
const historyPageSize = ref(30)
const inviteMemberId = ref<number | null>(null)
const composer = ref('')
const interactionUnreadCount = ref(0)
const lastMentionedAt = ref<string | null>(null)
const currentGroup = ref<GroupSummary | null>(null)
const currentGroupCheckIn = ref<GroupCheckInSummary | null>(null)
const currentGroupPolls = ref<GroupPoll[]>([])
const currentGroupEssences = ref<GroupEssenceRow[]>([])
const activeMultipleChoicePoll = ref<GroupPoll | null>(null)
const activeUserProfile = ref<UserProfileSummary | null>(null)
const groupChatSummaries = ref<GroupChatSummaryListItem[]>([])
const activeGroupChatSummary = ref<GroupChatSummaryDetail | null>(null)
const activeRedPacketDetail = ref<RedPacketDetail | null>(null)
const replyTarget = ref<Message | null>(null)
const forwardDialogVisible = ref(false)
const transferDialogVisible = ref(false)
const redPacketDialogVisible = ref(false)
const redPacketDetailDialogVisible = ref(false)
const forwardSourceMessage = ref<Message | null>(null)
const forwardSourceMessages = ref<Message[]>([])
const forwardDialogMode = ref<ForwardDialogMode>('single')
const forwardTargetConversationId = ref<number | null>(null)
const walletSnapshot = ref<WalletProfile | null>(null)
const typingIndicator = ref('')
const typingIndicatorTimer = ref<number | null>(null)
const typingStopTimer = ref<number | null>(null)
const groupAvatarUploadBusy = ref(false)
const draftHydrating = ref(false)
const draftSaveTimer = ref<number | null>(null)
const remoteAudioRef = ref<HTMLAudioElement | null>(null)
const localVideoRef = ref<HTMLVideoElement | null>(null)
const remoteVideoRef = ref<HTMLVideoElement | null>(null)
const messageStreamRef = ref<HTMLElement | null>(null)
const unreadDividerRef = ref<HTMLElement | null>(null)
const momentNoticeCount = ref(0)
const conversationDrafts = ref<Record<number, ConversationDraft>>({})
const conversationJustOpenedAt = ref(0)
const pendingUnreadConversationId = ref<number | null>(null)
const unreadScrollTimer = ref<number | null>(null)
const unreadDividerFadeConversationId = ref<number | null>(null)
const unreadDividerFadeIndex = ref(-1)
const unreadDividerFadeTimer = ref<number | null>(null)
const selectedPollOptionIds = ref<number[]>([])
const multiSelectMode = ref(false)
const selectedMessageIds = ref<number[]>([])
const focusedMessageId = ref<number | null>(null)
const focusedMessageTimer = ref<number | null>(null)
const headerActionsCollapsed = ref(true)
const chatGroupBarCollapsed = ref(true)
const stickerPopoverVisible = ref(false)
const stickerPopoverCloseTimer = ref<number | null>(null)
const activeGroupInfoPanel = ref<CollapsibleGroupPanelKey | null>(null)
const statusOptions: Array<{ label: string, value: UserPresenceStatus }> = [
  { label: '在线', value: 'ONLINE' },
  { label: '忙碌', value: 'BUSY' },
  { label: '离开', value: 'AWAY' },
  { label: '隐身', value: 'INVISIBLE' },
  { label: 'Q我吧', value: 'Q_ME' },
  { label: '勿扰', value: 'DO_NOT_DISTURB' },
]
const callState = ref<'idle' | 'calling' | 'incoming' | 'connecting' | 'connected'>('idle')
const currentCallSessionId = ref<string | null>(null)
const currentCallConversationId = ref<number | null>(null)
const currentCallType = ref<CallType>('voice')
const callPeerName = ref('')
const callStatusText = ref('')
const pendingIncomingCall = ref<CallInvitePayload | null>(null)
const localCallStream = ref<MediaStream | null>(null)
const remoteCallStream = ref<MediaStream | null>(null)
const peerConnection = ref<RTCPeerConnection | null>(null)
const pendingRemoteCandidates = ref<RTCIceCandidateInit[]>([])
const callTimer = ref<number | null>(null)
const callElapsedSeconds = ref(0)
const outgoingCallTimeoutTimer = ref<number | null>(null)
const currentCallStartedAt = ref<number | null>(null)
const currentCallVideoFallbackNotified = ref(false)
const loadingGroupEssences = ref(false)
const loadingGroupChatSummaries = ref(false)
const loadingGroupChatSummaryDetail = ref(false)
const generatingGroupChatSummary = ref(false)
const selectedGroupChatSummaryId = ref<number | null>(null)
const groupChatSummaryListError = ref('')
const groupChatSummaryDetailError = ref('')
const groupSummaryDetailContentRef = ref<HTMLElement | null>(null)
const groupSummaryDetailDrag = reactive({
  active: false,
  startX: 0,
  startY: 0,
  scrollLeft: 0,
  scrollTop: 0,
})
const transferForm = reactive({
  amountText: '',
  remark: '',
})
const redPacketForm = reactive({
  amountText: '',
  totalCount: 1,
  distributionType: 'FIXED',
})

const profileForm = reactive({
  nickname: '',
  avatarUrl: '',
  signature: '',
  qzoneUrl: '',
  status: 'ONLINE' as UserPresenceStatus,
})

const addFriendForm = reactive({
  targetUsername: '',
  verifyMessage: '你好，我想添加你为好友。',
})

const createGroupForm = reactive({
  groupName: '',
  groupAvatar: '',
  notice: '',
  memberIds: [] as number[],
})

const groupNoticeForm = reactive({
  notice: '',
})

const createPollForm = reactive({
  question: '',
  options: ['', ''],
  multipleChoice: false,
})

const emojiChoices = [':)', ':D', ';)', '<3', ':P', ':O', ':|', ':(', '^_^', '++']
const favoriteMessages = ref<ReturnType<typeof listFavoriteMessages>>([])
const stickerPack = ref<StickerPackItem[]>([])
const mutedConversationIds = ref<number[]>([])
const conversationTonePreferences = ref<Record<number, ConversationAlertTone>>({})
const specialCareToneDefaultConversationIds = ref<number[]>([])
const toneOptions: Array<{ label: string, value: ConversationAlertTone }> = [
  { label: '经典提示音', value: 'classic' },
  { label: '轻柔提示音', value: 'soft' },
  { label: '清脆提示音', value: 'chime' },
  { label: '甘露提示音', value: 'ganlu' },
]

const selectedConversationMuted = computed(() =>
  selectedConversationId.value !== null && mutedConversationIds.value.includes(selectedConversationId.value),
)
const selectedConversation = computed(() => conversations.value.find((item) => item.id === selectedConversationId.value) ?? null)
const profile = computed<AuthUser | null>(() => authStore.user)
const selectedConversationPeerUserId = computed(() =>
  selectedConversation.value?.type === 'PRIVATE'
    ? (selectedConversation.value.privatePeerUserId ?? null)
    : null,
)
const selectedConversationTone = computed<ConversationAlertTone>(() => {
  if (!selectedConversationId.value) {
    return 'classic'
  }
  const explicitTone = conversationTonePreferences.value[selectedConversationId.value]
  if (explicitTone) {
    return explicitTone
  }
  if (
    selectedConversationPeerUserId.value
    && friends.value.some((friend) => friend.userId === selectedConversationPeerUserId.value && friend.specialCare)
  ) {
    return 'ganlu'
  }
  return 'classic'
})
const selectedConversationUsesSpecialCareTone = computed(() =>
  Boolean(
    selectedConversationPeerUserId.value
    && friends.value.some((friend) => friend.userId === selectedConversationPeerUserId.value && friend.specialCare),
  ),
)
const selectedGroupId = computed(() => selectedConversation.value?.groupId ?? null)
const currentGroupMember = computed(() =>
  groupMembers.value.find((member) => member.userId === profile.value?.id) ?? null,
)
const canManageGroup = computed(() => {
  const role = currentGroupMember.value?.role
  return role === 'OWNER' || role === 'ADMIN'
})
const canOwnGroup = computed(() => currentGroupMember.value?.role === 'OWNER')
const isCurrentGroupDisbanded = computed(() =>
  selectedConversation.value?.type === 'GROUP'
  && (selectedConversation.value.groupStatus === 'DISBANDED' || currentGroup.value?.status === 'DISBANDED'),
)
const canManageActiveGroup = computed(() => canManageGroup.value && !isCurrentGroupDisbanded.value)
const canOwnActiveGroup = computed(() => canOwnGroup.value && !isCurrentGroupDisbanded.value)
const availableInviteFriends = computed(() => {
  const memberIds = new Set(groupMembers.value.map((member) => member.userId))
  return friends.value.filter((friend) => !memberIds.has(friend.userId))
})
const mentionOptions = computed(() => {
  if (selectedConversation.value?.type !== 'GROUP') {
    return []
  }
  return groupMembers.value.filter((member) => member.userId !== profile.value?.id)
})
const historyFilterActive = computed(() => Boolean(historyKeyword.value.trim()) || historyRange.value.length === 2)
const canLoadMoreHistory = computed(() => messages.value.length >= historyPageSize.value)
const favoriteMessageKeySet = computed(() => new Set(favoriteMessages.value.map((item) => item.key)))
const MERGED_FORWARD_CONTENT_LIMIT = 4000
const selectableMessages = computed(() => messages.value.filter((message) => isMessageSelectable(message)))
const selectedBatchMessages = computed(() => {
  if (!selectedMessageIds.value.length) {
    return []
  }
  const messageMap = new Map(messages.value.map((message) => [message.id, message]))
  return selectedMessageIds.value
    .map((messageId) => messageMap.get(messageId))
    .filter((message): message is Message => Boolean(message))
})
const allSelectableMessagesSelected = computed(() =>
  selectableMessages.value.length > 0
  && selectableMessages.value.every((message) => selectedMessageIds.value.includes(message.id)),
)
const batchForwardPreview = computed(() => {
  if (forwardDialogMode.value === 'single') {
    return buildMessagePreview(forwardSourceMessage.value)
  }
  if (forwardDialogMode.value === 'merge') {
    return buildMergedForwardContent(forwardSourceMessages.value)
  }
  return forwardSourceMessages.value
    .map((message, index) => `${index + 1}. ${message.sender.nickname} ${formatMessageTime(message.sendTime)} ${buildMessagePreview(message)}`)
    .join('\n')
})
const forwardDialogTitle = computed(() => {
  if (forwardDialogMode.value === 'merge') {
    return '合并转发消息'
  }
  if (forwardDialogMode.value === 'sequential') {
    return '逐条转发消息'
  }
  return '转发消息'
})
const mentionBannerText = computed(() =>
  lastMentionedAt.value ? `你在 ${dayjs(lastMentionedAt.value).format('MM-DD HH:mm:ss')} 被 @ 了。` : '',
)
const isMutedInCurrentGroup = computed(() => isServerTimeAfter(currentGroupMember.value?.muteEndTime ?? null))
const muteBannerText = computed(() => {
  const muteEnd = currentGroupMember.value?.muteEndTime
  if (!muteEnd || !isServerTimeAfter(muteEnd)) {
    return ''
  }
  return `你已被禁言，截止到 ${formatServerTime(muteEnd, 'MM-DD HH:mm')}。`
})
const canLeaveCurrentGroup = computed(() =>
  Boolean(selectedConversation.value?.type === 'GROUP' && currentGroupMember.value?.role !== 'OWNER' && !isCurrentGroupDisbanded.value),
)
const canCheckInCurrentGroup = computed(() =>
  Boolean(
    selectedConversation.value?.type === 'GROUP'
    && selectedGroupId.value
    && currentGroupCheckIn.value
    && !currentGroupCheckIn.value.checkedInToday
    && !isCurrentGroupDisbanded.value,
  ),
)
const canStartVoiceCall = computed(() =>
  selectedConversation.value?.type === 'PRIVATE'
  && socketReady.value
  && callState.value === 'idle'
  && Boolean(selectedConversation.value?.privatePeerUserId),
)
const canStartVideoCall = computed(() => canStartVoiceCall.value)
const hasLocalVideoTrack = computed(() => Boolean(localCallStream.value?.getVideoTracks().length))
const hasRemoteVideoTrack = computed(() => Boolean(remoteCallStream.value?.getVideoTracks().length))
const signatureLength = computed(() => profileForm.signature.length)
const signatureRemaining = computed(() => Math.max(0, 255 - signatureLength.value))
const callDurationText = computed(() => {
  const minutes = Math.floor(callElapsedSeconds.value / 60)
  const seconds = callElapsedSeconds.value % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
})
const callBannerTitle = computed(() => callStatusText.value || `${formatCallLabel(currentCallType.value)}中`)
const currentDraftEntry = computed(() =>
  selectedConversationId.value ? (conversationDrafts.value[selectedConversationId.value] ?? null) : null,
)

function resetProfileForm(user: AuthUser | null = authStore.user) {
  profileForm.nickname = user?.nickname ?? ''
  profileForm.avatarUrl = user?.avatarUrl ?? ''
  profileForm.signature = user?.signature ?? ''
  profileForm.qzoneUrl = user?.qzoneUrl ?? ''
  profileForm.status = (user?.status as UserPresenceStatus) ?? 'ONLINE'
}

function formatGroupRole(role?: string | null) {
  switch (role) {
    case 'OWNER':
      return '群主'
    case 'ADMIN':
      return '管理员'
    case 'MEMBER':
      return '成员'
    default:
      return role || '未知'
  }
}

function formatJoinRequestStatus(status?: string | null) {
  switch (status) {
    case 'PENDING':
      return '待处理'
    case 'APPROVED':
      return '已通过'
    case 'REJECTED':
      return '已拒绝'
    case 'CANCELED':
      return '已关闭'
    default:
      return status || '未知'
  }
}

function canEditGroupNicknameForMember(member: GroupMember) {
  if (member.userId === profile.value?.id) {
    return !isCurrentGroupDisbanded.value
  }
  if (!canManageGroup.value || isCurrentGroupDisbanded.value) {
    return false
  }
  if (canOwnGroup.value) {
    return true
  }
  return member.role === 'MEMBER'
}

function canModerateGroupMember(member: GroupMember) {
  if (!canManageGroup.value || isCurrentGroupDisbanded.value) {
    return false
  }
  if (member.userId === profile.value?.id || member.role === 'OWNER') {
    return false
  }
  if (canOwnGroup.value) {
    return true
  }
  return member.role === 'MEMBER'
}

function formatPresenceStatus(status?: string | null) {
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
      return status || ''
  }
}

function formatPresenceTone(status?: string | null) {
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
      return ''
  }
}

function resolveUserProfileSummary(
  userId: number,
  fallback?: { username?: string | null, nickname?: string | null, avatarUrl?: string | null },
) {
  const currentUser = profile.value
  if (currentUser && currentUser.id === userId) {
    return {
      userId,
      username: currentUser.username,
      nickname: currentUser.nickname,
      avatarUrl: currentUser.avatarUrl,
      signature: currentUser.signature,
      statusLabel: formatPresenceStatus(currentUser.status),
      statusTone: formatPresenceTone(currentUser.status),
      commonGroupCount: null,
      isFriend: true,
    } satisfies UserProfileSummary
  }

  const friend = friends.value.find((item) => item.userId === userId)
  if (friend) {
    return {
      userId,
      username: friend.username,
      nickname: friend.remark || friend.nickname,
      avatarUrl: friend.avatarUrl,
      signature: friend.signature,
      statusLabel: formatPresenceStatus(friend.status),
      statusTone: formatPresenceTone(friend.status),
      commonGroupCount: friend.commonGroupCount ?? null,
      isFriend: true,
    } satisfies UserProfileSummary
  }

  const member = groupMembers.value.find((item) => item.userId === userId)
  if (member) {
    return {
      userId,
      username: member.username,
      nickname: member.groupNickname || member.nickname,
      avatarUrl: member.avatarUrl,
      signature: '',
      groupRoleLabel: formatGroupRole(member.role),
      isFriend: false,
    } satisfies UserProfileSummary
  }

  return {
    userId,
    username: fallback?.username || 'unknown',
    nickname: fallback?.nickname || '用户',
    avatarUrl: fallback?.avatarUrl,
    signature: '',
    isFriend: false,
  } satisfies UserProfileSummary
}

function resolveHoverCardUser(
  userId: number,
  fallback?: { username?: string | null, nickname?: string | null, avatarUrl?: string | null },
) {
  const summary = resolveUserProfileSummary(userId, fallback)
  return {
    userId: summary.userId,
    username: summary.username,
    nickname: summary.nickname,
    avatarUrl: summary.avatarUrl,
    signature: summary.signature,
    statusLabel: summary.statusLabel,
    subtitle: summary.groupRoleLabel ? `群身份：${summary.groupRoleLabel}` : undefined,
  }
}

function canViewMomentsForUser(userId: number) {
  const summary = resolveUserProfileSummary(userId)
  return summary.isFriend || summary.userId === profile.value?.id
}

function openUserProfile(userId: number, fallback?: { username?: string | null, nickname?: string | null, avatarUrl?: string | null }) {
  activeUserProfile.value = resolveUserProfileSummary(userId, fallback)
  userProfileDialogVisible.value = true
}

function closeUserProfile() {
  userProfileDialogVisible.value = false
  activeUserProfile.value = null
}

async function openUserMoments(userId: number) {
  closeUserProfile()
  await router.push({ path: '/moments', query: { userId: String(userId) } })
}

function formatMessageTime(value?: string | null) {
  return formatServerTime(value, 'MM-DD HH:mm:ss')
}

function formatConversationTime(value?: string | null) {
  return formatServerTime(value, 'MM-DD HH:mm')
}

function formatGroupChatSummaryTitle(summary: GroupChatSummaryListItem | GroupChatSummaryDetail | null | undefined) {
  if (!summary) {
    return ''
  }
  const createdAt = formatServerTime(summary.createdAt, 'YYYY年M月D日HH时mm分')
  return `${createdAt} ${summary.groupNameSnapshot}群的聊天记录总结`
}

function conversationDisplayLabel(conversation: Conversation | null | undefined) {
  if (!conversation) {
    return ''
  }
  return conversation.privatePeerNickname || conversation.title
}

function formatMoney(amount?: number | null) {
  return ((amount ?? 0) / 100).toFixed(2)
}

function conversationDraftStorageKey() {
  return `${LOCAL_CONVERSATION_DRAFT_STORAGE_PREFIX}:${profile.value?.id || authStore.user?.id || 'guest'}`
}

function readLocalConversationDrafts() {
  if (typeof window === 'undefined') {
    return {} as Record<number, ConversationDraft>
  }
  const raw = window.localStorage.getItem(conversationDraftStorageKey())
  if (!raw) {
    return {} as Record<number, ConversationDraft>
  }
  try {
    const parsed = JSON.parse(raw) as Record<string, ConversationDraft>
    return Object.entries(parsed).reduce<Record<number, ConversationDraft>>((acc, [key, value]) => {
      const conversationId = Number(key)
      if (!conversationId || !value || typeof value.content !== 'string') {
        return acc
      }
      acc[conversationId] = {
        conversationId,
        content: value.content,
        updatedAt: value.updatedAt || new Date().toISOString(),
      }
      return acc
    }, {})
  } catch {
    return {} as Record<number, ConversationDraft>
  }
}

function persistLocalConversationDrafts() {
  if (typeof window === 'undefined') {
    return
  }
  const payload = Object.values(conversationDrafts.value).reduce<Record<number, ConversationDraft>>((acc, draft) => {
    if (!draft?.content?.trim()) {
      return acc
    }
    acc[draft.conversationId] = {
      conversationId: draft.conversationId,
      content: draft.content,
      updatedAt: draft.updatedAt,
    }
    return acc
  }, {})
  if (!Object.keys(payload).length) {
    window.localStorage.removeItem(conversationDraftStorageKey())
    return
  }
  window.localStorage.setItem(conversationDraftStorageKey(), JSON.stringify(payload))
}

function upsertConversationDraftState(conversationId: number, content: string, updatedAt = new Date().toISOString()) {
  const normalizedContent = content
  if (!normalizedContent.trim()) {
    delete conversationDrafts.value[conversationId]
  } else {
    conversationDrafts.value = {
      ...conversationDrafts.value,
      [conversationId]: {
        conversationId,
        content: normalizedContent,
        updatedAt,
      },
    }
  }
  persistLocalConversationDrafts()
}

function localDraftIsNewerThanRemote(localDraft?: ConversationDraft | null, remoteDraft?: ConversationDraft | null) {
  const localTime = parseServerTime(localDraft?.updatedAt)
  const remoteTime = parseServerTime(remoteDraft?.updatedAt)
  if (localTime && remoteTime) {
    return localTime.isAfter(remoteTime)
  }
  return Boolean(localDraft?.content?.trim() && !remoteDraft?.content?.trim())
}

function conversationPreviewText(conversation: Conversation) {
  const draft = conversationDrafts.value[conversation.id]
  if (draft?.content?.trim()) {
    return `[草稿] ${draft.content}`
  }
  return conversation.lastMessagePreview || '暂无消息。'
}

function buildAttentionLabel(conversation: Conversation | null | undefined) {
  if (!conversation) {
    return null
  }
  if (conversation.type === 'GROUP') {
    return `${conversation.title} 有新消息`
  }
  return conversationDisplayLabel(conversation)
}

function formatClockTime(value?: string | null) {
  return formatServerTime(value, 'HH:mm')
}

function hasUnread(conversation: Conversation) {
  return Number(conversation.unreadCount || 0) > 0
}

function unreadDividerIndex() {
  const conversation = selectedConversation.value
  if (!conversation || historyFilterActive.value) {
    return -1
  }
  const unreadCount = Number(conversation.unreadCount || 0)
  if (!unreadCount) {
    return -1
  }
  let remaining = unreadCount
  for (let index = messages.value.length - 1; index >= 0; index -= 1) {
    const message = messages.value[index]
    if (message.sender.id === profile.value?.id) {
      continue
    }
    remaining -= 1
    if (remaining === 0) {
      return index
    }
  }
  return 0
}

function shouldRenderUnreadDivider(index: number) {
  return index === unreadDividerIndex()
    || (selectedConversationId.value === unreadDividerFadeConversationId.value && index === unreadDividerFadeIndex.value)
}

function shouldFadeUnreadDivider(index: number) {
  return selectedConversationId.value === unreadDividerFadeConversationId.value && index === unreadDividerFadeIndex.value
}

function setUnreadDividerRef(el: Element | ComponentPublicInstance | null) {
  unreadDividerRef.value = el instanceof HTMLElement ? el : null
}

function cleanupUnreadDividerFadeTimer() {
  if (unreadDividerFadeTimer.value !== null) {
    window.clearTimeout(unreadDividerFadeTimer.value)
    unreadDividerFadeTimer.value = null
  }
}

function cleanupGroupSummaryDetailDrag() {
  document.removeEventListener('mousemove', handleGroupSummaryDetailDrag)
  document.removeEventListener('mouseup', stopGroupSummaryDetailDrag)
  groupSummaryDetailDrag.active = false
}

function handleGroupSummaryDetailDrag(event: MouseEvent) {
  if (!groupSummaryDetailDrag.active || !groupSummaryDetailContentRef.value) {
    return
  }
  const deltaX = event.clientX - groupSummaryDetailDrag.startX
  const deltaY = event.clientY - groupSummaryDetailDrag.startY
  groupSummaryDetailContentRef.value.scrollLeft = groupSummaryDetailDrag.scrollLeft - deltaX
  groupSummaryDetailContentRef.value.scrollTop = groupSummaryDetailDrag.scrollTop - deltaY
  event.preventDefault()
}

function stopGroupSummaryDetailDrag() {
  cleanupGroupSummaryDetailDrag()
}

function startGroupSummaryDetailDrag(event: MouseEvent) {
  if (event.button !== 0 || !groupSummaryDetailContentRef.value) {
    return
  }
  groupSummaryDetailDrag.active = true
  groupSummaryDetailDrag.startX = event.clientX
  groupSummaryDetailDrag.startY = event.clientY
  groupSummaryDetailDrag.scrollLeft = groupSummaryDetailContentRef.value.scrollLeft
  groupSummaryDetailDrag.scrollTop = groupSummaryDetailContentRef.value.scrollTop
  document.addEventListener('mousemove', handleGroupSummaryDetailDrag)
  document.addEventListener('mouseup', stopGroupSummaryDetailDrag)
  event.preventDefault()
}

function totalUnreadCount() {
  return conversations.value.reduce((total, item) => total + Number(item.unreadCount || 0), 0)
}

function syncUnreadAttention(status: UserPresenceStatus = profileForm.status) {
  const latestUnreadConversation = conversations.value.find((item) =>
    Number(item.unreadCount || 0) > 0 && !mutedConversationIds.value.includes(item.id),
  )
  updateUnreadAttention(
    totalUnreadCount(),
    buildAttentionLabel(latestUnreadConversation),
    status !== 'DO_NOT_DISTURB' && Boolean(latestUnreadConversation),
  )
}

function isConversationMuted(conversationId?: number | null) {
  return conversationId !== null && conversationId !== undefined && mutedConversationIds.value.includes(conversationId)
}

function mutedConversationStorageKey() {
  return `im-muted-conversations:${profile.value?.id || 'guest'}`
}

function loadFavoriteMessages() {
  if (!profile.value?.id) {
    favoriteMessages.value = []
    return
  }
  favoriteMessages.value = listFavoriteMessages(profile.value.id)
}

function loadStickerPack() {
  if (!profile.value?.id) {
    stickerPack.value = []
    return
  }
  stickerPack.value = listStickerPackItems(profile.value.id)
}

function refreshMessageCollections() {
  loadFavoriteMessages()
  loadStickerPack()
}

function toServerFilterValue(value: Date) {
  return dayjs(value).utcOffset(8).format('YYYY-MM-DDTHH:mm:ss')
}

onMounted(async () => {
  authStore.hydrate()
  if (!authStore.token) {
    await router.push('/login')
    return
  }
  await bootstrap()
  requestDesktopNotificationPermission()
  window.addEventListener('paste', handlePaste)
  window.addEventListener('beforeunload', handleBeforeUnload)
  window.addEventListener('pagehide', handlePageHide)
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

watch(
  () => profile.value?.id,
  () => {
    refreshMessageCollections()
  },
  { immediate: true },
)

watch(
  () => route.query.dialog,
  (dialog) => {
    profileDialogVisible.value = dialog === 'profile'
  },
  { immediate: true },
)

watch(
  () => [route.query.conversationId, route.query.focusMessageId],
  async ([conversationId, focusMessageId]) => {
    const nextId = Number(conversationId || 0)
    const nextFocusMessageId = Number(focusMessageId || 0)
    if (!nextId || !conversations.value.length) {
      return
    }
    const exists = conversations.value.some((item) => item.id === nextId)
    if (!exists) {
      return
    }
    if (nextId !== selectedConversationId.value) {
      await openConversation(nextId, { focusMessageId: nextFocusMessageId || null })
      return
    }
    if (nextFocusMessageId) {
      await focusConversationMessage(nextId, nextFocusMessageId)
    }
  },
)

watch(profileDialogVisible, (visible) => {
  if (visible) {
    resetProfileForm()
  }
  if (!visible && route.query.dialog === 'profile') {
    void router.replace({ query: { ...route.query, dialog: undefined } })
  }
})

watch(groupPollVoteDialogVisible, (visible) => {
  if (!visible) {
    activeMultipleChoicePoll.value = null
    selectedPollOptionIds.value = []
  }
})

watch(groupPollDialogVisible, (visible) => {
  if (!visible) {
    createPollForm.question = ''
    createPollForm.options = ['', '']
    createPollForm.multipleChoice = false
  }
})

watch(groupSummaryDialogVisible, (visible) => {
  if (!visible) {
    cleanupGroupSummaryDetailDrag()
    resetGroupChatSummaryState()
  }
})

watch(forwardDialogVisible, (visible) => {
  if (!visible) {
    forwardSourceMessage.value = null
    forwardSourceMessages.value = []
    forwardDialogMode.value = 'single'
    forwardTargetConversationId.value = null
  }
})

watch(userProfileDialogVisible, (visible) => {
  if (!visible) {
    activeUserProfile.value = null
  }
})

watch(
  () => messages.value.length,
  async () => {
    syncSelectedMessageIds()
    if (!pendingUnreadConversationId.value) {
      return
    }
    await nextTick()
    scheduleUnreadVisibilityCheck()
  },
)

watch([localCallStream, remoteCallStream, localVideoRef, remoteVideoRef, remoteAudioRef], async () => {
  await nextTick()
  attachLocalVideo()
  attachRemoteVideo()
  attachRemoteAudio()
})

onBeforeUnmount(() => {
  cleanupUnreadScrollTimer()
  cleanupUnreadDividerFadeTimer()
  cleanupGroupSummaryDetailDrag()
  void endCurrentCall('hangup', false)
  disconnectSocket()
  cleanupRecorder()
  cleanupTypingTimers()
  cleanupStickerPopoverTimer()
  window.removeEventListener('paste', handlePaste)
  window.removeEventListener('beforeunload', handleBeforeUnload)
  window.removeEventListener('pagehide', handlePageHide)
  document.removeEventListener('visibilitychange', handleVisibilityChange)
})

async function bootstrap() {
  loadingSidebar.value = true
  try {
    await loadProfile()
    await Promise.all([
      loadFriends(),
      loadFriendRequests(),
      loadIncomingGroupJoinRequests(),
      loadConversations(),
    ])
    await loadMomentNoticeCount()
    const preferredConversationId = Number(route.query.conversationId || 0)
    const preferredFocusMessageId = Number(route.query.focusMessageId || 0)
    const initialConversation = conversations.value.find((item) => item.id === preferredConversationId) ?? conversations.value[0]
    if (initialConversation) {
      await openConversation(initialConversation.id, {
        focusMessageId: initialConversation.id === preferredConversationId && preferredFocusMessageId
          ? preferredFocusMessageId
          : null,
      })
    }
    await hydratePendingIncomingCall()
    connectSocket()
  } finally {
    loadingSidebar.value = false
  }
}

async function loadProfile() {
  const data = await unwrap<AuthUser>(api.get('/api/users/me'))
  authStore.setUser(data)
  loadMutedConversations()
  loadConversationTonePreferences()
  resetProfileForm(data)
  await Promise.all([
    loadWalletSnapshot().catch(() => {
      walletSnapshot.value = null
    }),
    loadInteractionUnreadCount(),
  ])
  if (conversations.value.length) {
    syncUnreadAttention(profileForm.status)
  }
  const rememberedStatus = localStorage.getItem(`im-user-status:${data.id}`) as UserPresenceStatus | null
  if (rememberedStatus && rememberedStatus !== profileForm.status && rememberedStatus !== 'OFFLINE' && rememberedStatus !== 'DISABLED') {
    await changePresenceStatus(rememberedStatus, false)
  }
}

async function loadMomentNoticeCount() {
  await loadInteractionUnreadCount()
}

async function loadInteractionUnreadCount() {
  if (!authStore.user?.id) {
    interactionUnreadCount.value = 0
    momentNoticeCount.value = 0
    return
  }
  const interactions = await unwrap<MomentInteraction[]>(api.get('/api/moments/interactions'))
  const unread = interactions.filter((item) => !item.read).length
  interactionUnreadCount.value = unread
  momentNoticeCount.value = unread
}

async function loadWalletSnapshot() {
  if (!authStore.user?.id) {
    walletSnapshot.value = null
    return
  }
  walletSnapshot.value = await unwrap<WalletProfile>(api.get('/api/wallet/me'))
}

async function loadConversationDrafts() {
  const drafts = await unwrap<ConversationDraft[]>(api.get('/api/conversations/drafts'))
  const remoteDrafts = Object.fromEntries(drafts.map((item) => [item.conversationId, item]))
  const localDrafts = readLocalConversationDrafts()
  const merged = { ...remoteDrafts }
  for (const [rawConversationId, localDraft] of Object.entries(localDrafts)) {
    const conversationId = Number(rawConversationId)
    const remoteDraft = remoteDrafts[conversationId]
    if (!remoteDraft || localDraftIsNewerThanRemote(localDraft, remoteDraft)) {
      merged[conversationId] = localDraft
    }
  }
  conversationDrafts.value = merged
  persistLocalConversationDrafts()
}

async function hydrateConversationDraft(conversationId: number) {
  draftHydrating.value = true
  try {
    const localDraft = conversationDrafts.value[conversationId] ?? readLocalConversationDrafts()[conversationId] ?? null
    const remoteDraft = await unwrap<ConversationDraft | null>(api.get(`/api/conversations/${conversationId}/draft`))
    const useLocalDraft = localDraftIsNewerThanRemote(localDraft, remoteDraft)
    const resolvedDraft = useLocalDraft ? localDraft : remoteDraft
    if (resolvedDraft) {
      upsertConversationDraftState(conversationId, resolvedDraft.content, resolvedDraft.updatedAt)
      composer.value = resolvedDraft.content
      if (useLocalDraft) {
        void saveConversationDraft(conversationId, resolvedDraft.content).catch(() => {})
      }
    } else {
      delete conversationDrafts.value[conversationId]
      persistLocalConversationDrafts()
      composer.value = ''
    }
  } finally {
    draftHydrating.value = false
  }
}

async function saveConversationDraft(conversationId: number, content: string) {
  const normalized = content.trim()
  if (!normalized) {
    await unwrap(api.delete(`/api/conversations/${conversationId}/draft`))
    delete conversationDrafts.value[conversationId]
    persistLocalConversationDrafts()
    return
  }
  const draft = await unwrap<ConversationDraft | null>(api.put(`/api/conversations/${conversationId}/draft`, {
    content,
  }))
  if (draft) {
    upsertConversationDraftState(conversationId, draft.content, draft.updatedAt)
  }
}

function cleanupDraftSaveTimer() {
  if (draftSaveTimer.value !== null) {
    window.clearTimeout(draftSaveTimer.value)
    draftSaveTimer.value = null
  }
}

function scheduleDraftSave() {
  if (!selectedConversationId.value || draftHydrating.value) {
    return
  }
  cleanupDraftSaveTimer()
  const conversationId = selectedConversationId.value
  const content = composer.value
  draftSaveTimer.value = window.setTimeout(() => {
    draftSaveTimer.value = null
    void saveConversationDraft(conversationId, content).catch(() => {})
  }, 500)
}

async function flushConversationDraft(conversationId?: number | null) {
  cleanupDraftSaveTimer()
  if (!conversationId) {
    return
  }
  await saveConversationDraft(conversationId, selectedConversationId.value === conversationId ? composer.value : (conversationDrafts.value[conversationId]?.content ?? ''))
}

async function loadConversations() {
  conversations.value = await unwrap<Conversation[]>(api.get('/api/conversations'))
  await loadConversationDrafts()
  syncUnreadAttention()
  if (socketReady.value) {
    resubscribeConversations()
  }
}

function buildMessageQueryParams(size = historyPageSize.value) {
  const params: Record<string, unknown> = {
    page: 0,
    size,
  }
  const keyword = historyKeyword.value.trim()
  if (keyword) {
    params.keyword = keyword
  }
  if (historyRange.value.length === 2) {
    params.from = toServerFilterValue(historyRange.value[0])
    params.to = toServerFilterValue(historyRange.value[1])
  }
  return params
}

async function loadMessages(conversationId: number, markRead = true) {
  loadingHistory.value = true
  try {
    messages.value = await unwrap<Message[]>(api.get(`/api/messages/conversations/${conversationId}`, {
      params: buildMessageQueryParams(),
    }))
    if (markRead) {
      const conversation = conversations.value.find((item) => item.id === conversationId)
      const unreadCount = Number(conversation?.unreadCount || 0)
      pendingUnreadConversationId.value = unreadCount > 0 && !historyFilterActive.value ? conversationId : null
      await nextTick()
      if (pendingUnreadConversationId.value === conversationId && unreadDividerRef.value) {
        unreadDividerRef.value.scrollIntoView({ behavior: 'smooth', block: 'center' })
        scheduleUnreadVisibilityCheck()
      }
    }
  } finally {
    loadingHistory.value = false
  }
}

async function loadMessagesAround(conversationId: number, messageId: number, markRead = false) {
  loadingHistory.value = true
  try {
    messages.value = await unwrap<Message[]>(api.get(`/api/messages/conversations/${conversationId}/around/${messageId}`, {
      params: { before: 20, after: 20 },
    }))
    if (markRead) {
      const conversation = conversations.value.find((item) => item.id === conversationId)
      const unreadCount = Number(conversation?.unreadCount || 0)
      pendingUnreadConversationId.value = unreadCount > 0 && !historyFilterActive.value ? conversationId : null
    }
  } finally {
    loadingHistory.value = false
  }
}

async function loadFriends() {
  friends.value = await unwrap<Friend[]>(api.get('/api/friends'))
  syncSpecialCareUserIds(authStore.user?.id, friends.value)
}

async function loadFriendRequests() {
  friendRequests.value = await unwrap<FriendRequest[]>(api.get('/api/friends/requests'))
}

async function loadIncomingGroupJoinRequests() {
  incomingGroupJoinRequests.value = await unwrap<GroupJoinRequest[]>(api.get('/api/groups/join-requests/incoming')).catch(() => [])
}

async function loadGroupMembers(groupId: number) {
  groupMembers.value = await unwrap<GroupMember[]>(api.get(`/api/groups/${groupId}/members`))
}

async function loadCurrentGroup(groupId: number) {
  try {
    currentGroup.value = await unwrap<GroupSummary>(api.get(`/api/groups/${groupId}`))
  } catch {
    currentGroup.value = currentGroup.value && currentGroup.value.id === groupId ? currentGroup.value : {
      id: groupId,
      conversationId: selectedConversationId.value ?? 0,
      groupName: selectedConversation.value?.title ?? '',
      groupAvatar: selectedConversation.value?.avatarUrl ?? '',
      notice: currentGroup.value?.id === groupId ? currentGroup.value.notice : '',
      ownerId: 0,
      status: (selectedConversation.value?.groupStatus as GroupSummary['status']) ?? 'ACTIVE',
      disbandedAt: selectedConversation.value?.groupDisbandedAt ?? null,
    }
  }
  groupNoticeForm.notice = currentGroup.value.notice ?? ''
}

async function loadCurrentGroupJoinRequests(groupId: number) {
  currentGroupJoinRequests.value = await unwrap<GroupJoinRequest[]>(api.get(`/api/groups/${groupId}/join-requests`)).catch(() => [])
}

async function loadCurrentGroupCheckIn(groupId: number) {
  try {
    currentGroupCheckIn.value = await unwrap<GroupCheckInSummary>(api.get(`/api/groups/${groupId}/check-ins/today`))
  } catch {
    currentGroupCheckIn.value = null
  }
}

async function loadCurrentGroupPolls(groupId: number) {
  try {
    currentGroupPolls.value = await unwrap<GroupPoll[]>(api.get(`/api/groups/${groupId}/polls`))
  } catch {
    currentGroupPolls.value = []
  }
}

async function loadCurrentGroupEssences(groupId: number, withLoading = false) {
  if (withLoading) {
    loadingGroupEssences.value = true
  }
  try {
    currentGroupEssences.value = await unwrap<GroupEssenceRow[]>(api.get(`/api/groups/${groupId}/essences`))
  } catch {
    currentGroupEssences.value = []
  } finally {
    if (withLoading) {
      loadingGroupEssences.value = false
    }
  }
}

function resetGroupChatSummaryState() {
  groupChatSummaries.value = []
  activeGroupChatSummary.value = null
  selectedGroupChatSummaryId.value = null
  groupChatSummaryListError.value = ''
  groupChatSummaryDetailError.value = ''
  loadingGroupChatSummaries.value = false
  loadingGroupChatSummaryDetail.value = false
  generatingGroupChatSummary.value = false
}

function toGroupChatSummaryListItem(summary: GroupChatSummaryDetail): GroupChatSummaryListItem {
  return {
    id: summary.id,
    groupId: summary.groupId,
    conversationId: summary.conversationId,
    groupNameSnapshot: summary.groupNameSnapshot,
    scopeLabel: summary.scopeLabel,
    messageCount: summary.messageCount,
    rangeStart: summary.rangeStart,
    rangeEnd: summary.rangeEnd,
    createdAt: summary.createdAt,
    createdByNickname: summary.createdByNickname,
  }
}

async function loadGroupChatSummaryDetail(groupId: number, summaryId: number, withLoading = false) {
  if (withLoading) {
    loadingGroupChatSummaryDetail.value = true
  }
  groupChatSummaryDetailError.value = ''
  try {
    activeGroupChatSummary.value = await unwrap<GroupChatSummaryDetail>(api.get(`/api/groups/${groupId}/summaries/${summaryId}`))
    selectedGroupChatSummaryId.value = summaryId
  } catch (error) {
    activeGroupChatSummary.value = null
    groupChatSummaryDetailError.value = extractErrorMessage(error, '加载聊天总结详情失败。')
  } finally {
    if (withLoading) {
      loadingGroupChatSummaryDetail.value = false
    }
  }
}

async function selectGroupChatSummary(summaryId: number) {
  if (!selectedGroupId.value) {
    return
  }
  if (selectedGroupChatSummaryId.value === summaryId && activeGroupChatSummary.value?.id === summaryId) {
    return
  }
  selectedGroupChatSummaryId.value = summaryId
  await loadGroupChatSummaryDetail(selectedGroupId.value, summaryId, true)
}

async function loadGroupChatSummaries(groupId: number, withLoading = false) {
  if (withLoading) {
    loadingGroupChatSummaries.value = true
  }
  groupChatSummaryListError.value = ''
  try {
    const summaries = await unwrap<GroupChatSummaryListItem[]>(api.get(`/api/groups/${groupId}/summaries`))
    groupChatSummaries.value = summaries
    if (!summaries.length) {
      activeGroupChatSummary.value = null
      selectedGroupChatSummaryId.value = null
      groupChatSummaryDetailError.value = ''
      return
    }
    const preferredId = selectedGroupChatSummaryId.value && summaries.some((item) => item.id === selectedGroupChatSummaryId.value)
      ? selectedGroupChatSummaryId.value
      : summaries[0].id
    await loadGroupChatSummaryDetail(groupId, preferredId, true)
  } catch (error) {
    groupChatSummaries.value = []
    activeGroupChatSummary.value = null
    selectedGroupChatSummaryId.value = null
    groupChatSummaryListError.value = extractErrorMessage(error, '加载聊天总结失败。')
  } finally {
    if (withLoading) {
      loadingGroupChatSummaries.value = false
    }
  }
}

async function refreshCurrentConversationData() {
  if (!selectedConversationId.value) {
    return
  }
  await loadMessages(selectedConversationId.value, false)
  if (selectedGroupId.value) {
    await Promise.all([
      loadGroupMembers(selectedGroupId.value),
      loadCurrentGroup(selectedGroupId.value),
      loadCurrentGroupCheckIn(selectedGroupId.value),
      loadCurrentGroupPolls(selectedGroupId.value),
      loadCurrentGroupEssences(selectedGroupId.value),
    ])
  } else {
    groupMembers.value = []
    currentGroup.value = null
    currentGroupCheckIn.value = null
    currentGroupPolls.value = []
    currentGroupEssences.value = []
    currentGroupJoinRequests.value = []
  }
}

async function focusConversationMessage(conversationId: number, messageId: number) {
  try {
    await loadMessagesAround(conversationId, messageId, false)
    await nextTick()
    highlightFocusedMessage(messageId)
    clearFocusMessageRouteQuery()
  } catch (error) {
    await loadMessages(conversationId, false)
    ElMessage.error(extractErrorMessage(error, '定位消息失败。'))
  }
}

function clearFocusMessageRouteQuery() {
  if (!route.query.focusMessageId) {
    return
  }
  void router.replace({
    query: {
      ...route.query,
      focusMessageId: undefined,
    },
  })
}

function clearFocusedMessage() {
  focusedMessageId.value = null
  if (focusedMessageTimer.value !== null) {
    window.clearTimeout(focusedMessageTimer.value)
    focusedMessageTimer.value = null
  }
}

function highlightFocusedMessage(messageId: number) {
  clearFocusedMessage()
  focusedMessageId.value = messageId
  window.setTimeout(() => {
    const target = document.querySelector<HTMLElement>(`[data-message-id="${messageId}"]`)
    target?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }, 30)
  focusedMessageTimer.value = window.setTimeout(() => {
    focusedMessageId.value = null
    focusedMessageTimer.value = null
  }, 2600)
}

async function openConversation(conversationId: number, options?: { focusMessageId?: number | null }) {
  const previousConversationId = selectedConversationId.value
  if (previousConversationId && previousConversationId !== conversationId) {
    try {
      await flushConversationDraft(previousConversationId)
    } catch {
      ElMessage.warning('上一会话的草稿已暂存在本地，稍后会继续同步。')
    }
  }
  publishTyping(false)
  closeGroupPollDialog()
  closeGroupPollVoteDialog()
  closeGroupSummaryDialog()
  closeForwardDialog()
  exitMultiSelectMode()
  activeGroupInfoPanel.value = null
  selectedConversationId.value = conversationId
  conversationJustOpenedAt.value = Date.now()
  const nextQuery = {
    ...route.query,
    conversationId: String(conversationId),
    focusMessageId: options?.focusMessageId ? String(options.focusMessageId) : undefined,
  }
  if (String(route.query.conversationId || '') !== String(conversationId)
    || String(route.query.focusMessageId || '') !== String(options?.focusMessageId || '')) {
    void router.replace({ query: nextQuery })
  }
  selectedMentions.value = []
  inviteMemberId.value = null
  replyTarget.value = null
  typingIndicator.value = ''
  if (typingIndicatorTimer.value !== null) {
    window.clearTimeout(typingIndicatorTimer.value)
    typingIndicatorTimer.value = null
  }
  clearFocusedMessage()
  if (options?.focusMessageId) {
    await focusConversationMessage(conversationId, options.focusMessageId)
  } else {
    await loadMessages(conversationId)
  }
  await hydrateConversationDraft(conversationId)
  if (selectedConversation.value?.groupId) {
    await Promise.all([
      loadGroupMembers(selectedConversation.value.groupId),
      loadCurrentGroup(selectedConversation.value.groupId),
      loadCurrentGroupCheckIn(selectedConversation.value.groupId),
      loadCurrentGroupPolls(selectedConversation.value.groupId),
      loadCurrentGroupEssences(selectedConversation.value.groupId),
    ])
  } else {
    groupMembers.value = []
    currentGroup.value = null
    currentGroupCheckIn.value = null
    currentGroupPolls.value = []
    currentGroupEssences.value = []
    currentGroupJoinRequests.value = []
  }
  if (currentCallConversationId.value && currentCallConversationId.value !== conversationId && callState.value === 'incoming') {
    callStatusText.value = ''
  }
}

async function applyHistoryFilters() {
  if (!selectedConversationId.value) {
    return
  }
  historyPageSize.value = 30
  await loadMessages(selectedConversationId.value, false)
}

async function resetHistoryFilters() {
  historyKeyword.value = ''
  historyRange.value = []
  historyPageSize.value = 30
  if (selectedConversationId.value) {
    await loadMessages(selectedConversationId.value, false)
  }
}

async function loadMoreHistory() {
  if (!selectedConversationId.value) {
    return
  }
  historyPageSize.value += 20
  await loadMessages(selectedConversationId.value, false)
}

async function sendTextMessage() {
  if (!selectedConversationId.value || !composer.value.trim()) {
    return
  }
  if (!ensureCanSendMessage()) {
    return
  }
  const conversationId = selectedConversationId.value
  try {
    cleanupDraftSaveTimer()
    await sendMessagePayload(composer.value.trim(), 'TEXT')
    composer.value = ''
    upsertConversationDraftState(conversationId, '')
    selectedMentions.value = []
    replyTarget.value = null
    publishTyping(false)
    void saveConversationDraft(conversationId, '').catch(() => {})
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发送消息失败。'))
  }
}

async function sendMessagePayload(content: string, contentType: ContentType) {
  const conversationId = selectedConversationId.value
  if (!conversationId) {
    return
  }
  const payload = {
    conversationId,
    contentType,
    content,
    atUserIds: selectedMentions.value,
    replyToMessageId: replyTarget.value?.id ?? null,
  }
  await unwrap<Message>(api.post('/api/messages', payload))
  await Promise.all([
    selectedConversationId.value === conversationId ? loadMessages(conversationId, false) : Promise.resolve(),
    loadConversations(),
  ])
}

function appendEmoji(emoji: string) {
  composer.value += emoji
  syncComposerDraftState()
}

function cleanupStickerPopoverTimer() {
  if (stickerPopoverCloseTimer.value !== null) {
    window.clearTimeout(stickerPopoverCloseTimer.value)
    stickerPopoverCloseTimer.value = null
  }
}

function openStickerPopover() {
  cleanupStickerPopoverTimer()
  stickerPopoverVisible.value = true
}

function scheduleStickerPopoverClose() {
  cleanupStickerPopoverTimer()
  stickerPopoverCloseTimer.value = window.setTimeout(() => {
    stickerPopoverVisible.value = false
    stickerPopoverCloseTimer.value = null
  }, 180)
}

function toggleHeaderActionsCollapsed() {
  headerActionsCollapsed.value = !headerActionsCollapsed.value
}

function toggleChatGroupBarCollapsed() {
  chatGroupBarCollapsed.value = !chatGroupBarCollapsed.value
}

function toggleGroupInfoPanel(panel: CollapsibleGroupPanelKey) {
  activeGroupInfoPanel.value = activeGroupInfoPanel.value === panel ? null : panel
}

function loadMutedConversations() {
  const raw = window.localStorage.getItem(mutedConversationStorageKey())
  if (!raw) {
    mutedConversationIds.value = []
    return
  }
  try {
    const parsed = JSON.parse(raw) as number[]
    mutedConversationIds.value = Array.isArray(parsed)
      ? parsed.filter((item): item is number => typeof item === 'number')
      : []
  } catch {
    mutedConversationIds.value = []
  }
}

function persistMutedConversations() {
  window.localStorage.setItem(mutedConversationStorageKey(), JSON.stringify(mutedConversationIds.value))
}

function loadConversationTonePreferences() {
  conversationTonePreferences.value = readConversationTonePreferences(authStore.user?.id)
  specialCareToneDefaultConversationIds.value = loadSpecialCareToneDefaultConversationIds(authStore.user?.id)
}

function persistConversationTonePreferences() {
  writeConversationTonePreferences(authStore.user?.id, conversationTonePreferences.value)
}

async function playConversationTone(conversationId: number) {
  const conversation = conversations.value.find((item) => item.id === conversationId) ?? null
  const tone = resolveConversationAlertTone(
    profile.value?.id,
    conversationId,
    conversation?.type === 'PRIVATE' ? (conversation.privatePeerUserId ?? null) : null,
  )
  await playNotificationTone(tone)
}

function toggleConversationMute() {
  if (!selectedConversationId.value) {
    return
  }
  if (mutedConversationIds.value.includes(selectedConversationId.value)) {
    mutedConversationIds.value = mutedConversationIds.value.filter((id) => id !== selectedConversationId.value)
    persistMutedConversations()
    void loadConversations()
    ElMessage.success('当前会话已恢复消息提醒。')
    return
  }
  mutedConversationIds.value = [...mutedConversationIds.value, selectedConversationId.value]
  persistMutedConversations()
  void loadConversations()
  ElMessage.success('当前会话已静音。')
}

function updateConversationTone(tone: ConversationAlertTone) {
  if (!selectedConversationId.value) {
    return
  }
  unmarkSpecialCareToneDefaultConversation(profile.value?.id, selectedConversationId.value)
  specialCareToneDefaultConversationIds.value = specialCareToneDefaultConversationIds.value
    .filter((id) => id !== selectedConversationId.value)
  conversationTonePreferences.value = {
    ...conversationTonePreferences.value,
    [selectedConversationId.value]: tone,
  }
  persistConversationTonePreferences()
  void playNotificationTone(tone)
  ElMessage.success(`当前会话提示音已切换为${toneOptions.find((item) => item.value === tone)?.label || '新提示音'}。`)
}

function isMessageFavorited(message: Message) {
  return favoriteMessageKeySet.value.has(buildFavoriteMessageKey(message.conversationId, message.id))
}

function toggleMessageFavorite(message: Message) {
  if (!profile.value?.id) {
    return
  }
  const conversationTitle = conversations.value.find((item) => item.id === message.conversationId)?.title || selectedConversation.value?.title || '会话'
  const favorited = toggleFavoriteMessage(profile.value.id, {
    messageId: message.id,
    conversationId: message.conversationId,
    conversationTitle,
    contentType: message.contentType,
    content: message.content,
    sender: message.sender,
    sendTime: message.sendTime,
  })
  loadFavoriteMessages()
  ElMessage.success(favorited ? '消息已收藏。' : '已取消收藏。')
}

function isMessageSelectable(message: Message) {
  return !isSystemMessage(message) && !message.recalled && message.contentType !== 'RECALL'
}

function isMessageSelected(messageId: number) {
  return selectedMessageIds.value.includes(messageId)
}

function syncSelectedMessageIds() {
  if (!selectedMessageIds.value.length) {
    return
  }
  const visibleIds = new Set(selectableMessages.value.map((message) => message.id))
  const nextSelectedIds = selectedMessageIds.value.filter((messageId) => visibleIds.has(messageId))
  if (nextSelectedIds.length !== selectedMessageIds.value.length) {
    selectedMessageIds.value = nextSelectedIds
  }
  if (!selectedMessageIds.value.length) {
    multiSelectMode.value = false
  }
}

function exitMultiSelectMode() {
  multiSelectMode.value = false
  selectedMessageIds.value = []
}

function enterMultiSelectMode(message: Message) {
  if (!isMessageSelectable(message)) {
    return
  }
  multiSelectMode.value = true
  selectedMessageIds.value = [message.id]
}

function toggleSelectedMessage(messageId: number) {
  if (selectedMessageIds.value.includes(messageId)) {
    selectedMessageIds.value = selectedMessageIds.value.filter((id) => id !== messageId)
  } else {
    selectedMessageIds.value = [...selectedMessageIds.value, messageId]
  }
  if (!selectedMessageIds.value.length) {
    multiSelectMode.value = false
  } else {
    multiSelectMode.value = true
  }
}

function toggleSelectAllMessages() {
  if (allSelectableMessagesSelected.value) {
    exitMultiSelectMode()
    return
  }
  multiSelectMode.value = true
  selectedMessageIds.value = selectableMessages.value.map((message) => message.id)
}

function handleMessageContextMenu(message: Message, event: MouseEvent) {
  if (!isMessageSelectable(message)) {
    return
  }
  event.preventDefault()
  if (multiSelectMode.value) {
    if (!isMessageSelected(message.id)) {
      selectedMessageIds.value = [...selectedMessageIds.value, message.id]
    }
    return
  }
  enterMultiSelectMode(message)
}

function buildMergedForwardContent(sourceMessages: Message[]) {
  return sourceMessages
    .map((message) => `${message.sender.nickname} ${formatMessageTime(message.sendTime)}: ${buildMessagePreview(message)}`)
    .join('\n')
}

function ensureMergedForwardContentWithinLimit(sourceMessages: Message[], showMessage = true) {
  const mergedContent = buildMergedForwardContent(sourceMessages)
  if (mergedContent.length <= MERGED_FORWARD_CONTENT_LIMIT) {
    return true
  }
  if (showMessage) {
    ElMessage.error(`合并转发内容超过 ${MERGED_FORWARD_CONTENT_LIMIT} 字，请减少选择的消息后再试。`)
  }
  return false
}

function resolveForwardPayload(message: Message) {
  if (message.contentType === 'SYSTEM' || message.contentType === 'RECALL') {
    return {
      contentType: 'TEXT' as ContentType,
      content: buildMessagePreview(message),
    }
  }
  return {
    contentType: message.contentType,
    content: message.content,
  }
}

function openBatchForwardDialog(mode: Exclude<ForwardDialogMode, 'single'>) {
  if (!selectedBatchMessages.value.length) {
    ElMessage.warning('请至少选择一条消息。')
    return
  }
  if (mode === 'merge' && !ensureMergedForwardContentWithinLimit(selectedBatchMessages.value)) {
    return
  }
  forwardDialogMode.value = mode
  forwardSourceMessage.value = null
  forwardSourceMessages.value = [...selectedBatchMessages.value]
  forwardTargetConversationId.value = null
  forwardDialogVisible.value = true
}

function favoriteSelectedMessages() {
  if (!profile.value?.id || !selectedBatchMessages.value.length) {
    return
  }
  let addedCount = 0
  for (const message of selectedBatchMessages.value) {
    const conversationTitle = conversations.value.find((item) => item.id === message.conversationId)?.title || selectedConversation.value?.title || '会话'
    if (addFavoriteMessage(profile.value.id, {
      messageId: message.id,
      conversationId: message.conversationId,
      conversationTitle,
      contentType: message.contentType,
      content: message.content,
      sender: message.sender,
      sendTime: message.sendTime,
    })) {
      addedCount += 1
    }
  }
  loadFavoriteMessages()
  exitMultiSelectMode()
  if (!addedCount) {
    ElMessage.info('选中的消息都已经收藏过了。')
    return
  }
  ElMessage.success(`已收藏 ${addedCount} 条消息。`)
}

function canAddMessageToStickerPack(message: Message) {
  return selectedConversation.value?.type === 'GROUP' && message.contentType === 'IMAGE' && !message.recalled
}

function hasMessageSticker(message: Message) {
  return stickerPack.value.some((item) => item.imageUrl === message.content)
}

function addMessageToStickerPack(message: Message) {
  if (!profile.value?.id) {
    return
  }
  const added = addStickerPackItem(profile.value.id, {
    imageUrl: message.content,
    sourceMessageId: message.id,
    sourceConversationId: message.conversationId,
    sourceConversationTitle: selectedConversation.value?.title || '群聊',
  })
  if (!added) {
    ElMessage.info('这个图片已经在表情包里了。')
    return
  }
  loadStickerPack()
  ElMessage.success('已加入表情包。')
}

async function sendSticker(item: StickerPackItem) {
  if (!selectedConversationId.value) {
    ElMessage.warning('请先选择一个会话。')
    return
  }
  if (!ensureCanSendMessage()) {
    return
  }
  try {
    await sendMessagePayload(item.imageUrl, 'IMAGE')
    ElMessage.success('表情包已发送。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发送表情包失败。'))
  }
}

function removeSticker(item: StickerPackItem) {
  if (!profile.value?.id) {
    return
  }
  removeStickerPackItem(profile.value.id, item.id)
  loadStickerPack()
  ElMessage.success('已从表情包移除。')
}

function isSystemMessage(message: Message) {
  return message.contentType === 'SYSTEM' || Boolean(message.systemMeta)
}

function isCallRecordMessage(message: Message) {
  return message.systemMeta?.kind === 'CALL_RECORD'
}

function formatSystemMessageContent(message: Message) {
  return message.systemMeta?.summaryText || message.content || '系统消息'
}

function buildEssencePreview(item: { contentType: ContentType | string, content: string }) {
  switch (item.contentType) {
    case 'IMAGE':
      return '[图片]'
    case 'AUDIO':
      return '[语音]'
    case 'FILE':
      return '[文件]'
    case 'RECALL':
      return '这条消息已被撤回。'
    default:
      return item.content
  }
}

function canToggleMessageEssence(message: Message) {
  return selectedConversation.value?.type === 'GROUP'
    && canManageActiveGroup.value
    && !message.recalled
    && !isSystemMessage(message)
}

async function openGroupEssenceDialog() {
  if (!selectedGroupId.value) {
    return
  }
  groupEssenceDialogVisible.value = true
  await loadCurrentGroupEssences(selectedGroupId.value, true)
}

async function openGroupSummaryDialog() {
  if (!selectedGroupId.value) {
    return
  }
  resetGroupChatSummaryState()
  groupSummaryDialogVisible.value = true
  await loadGroupChatSummaries(selectedGroupId.value, true)
}

function closeGroupSummaryDialog() {
  cleanupGroupSummaryDetailDrag()
  groupSummaryDialogVisible.value = false
  resetGroupChatSummaryState()
}

async function refreshGroupChatSummaryHistory() {
  if (!selectedGroupId.value) {
    return
  }
  await loadGroupChatSummaries(selectedGroupId.value, true)
}

async function generateGroupChatSummary() {
  if (!selectedGroupId.value) {
    return
  }
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持生成新的聊天总结。')
    return
  }
  generatingGroupChatSummary.value = true
  groupChatSummaryListError.value = ''
  groupChatSummaryDetailError.value = ''
  try {
    const summary = await unwrap<GroupChatSummaryDetail>(api.post(`/api/groups/${selectedGroupId.value}/summaries`))
    activeGroupChatSummary.value = summary
    selectedGroupChatSummaryId.value = summary.id
    groupChatSummaries.value = [
      toGroupChatSummaryListItem(summary),
      ...groupChatSummaries.value.filter((item) => item.id !== summary.id),
    ]
    ElMessage.success('聊天总结已生成，可通过“总结聊天记录查看”查看历史记录。')
  } catch (error) {
    const message = extractErrorMessage(error, '生成聊天总结失败。')
    groupChatSummaryDetailError.value = message
    ElMessage.error(message)
  } finally {
    generatingGroupChatSummary.value = false
  }
}

async function markGroupEssence(message: Message) {
  if (!selectedGroupId.value || !canToggleMessageEssence(message)) {
    return
  }
  try {
    await unwrap<GroupEssenceRow>(api.post(`/api/groups/${selectedGroupId.value}/essences/${message.id}`))
    await refreshCurrentConversationData()
    ElMessage.success('这条消息已加入群精华。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '设置群精华失败。'))
  }
}

async function clearGroupEssence(messageId: number) {
  if (!selectedGroupId.value || !canManageActiveGroup.value) {
    return
  }
  try {
    await unwrap(api.delete(`/api/groups/${selectedGroupId.value}/essences/${messageId}`))
    await refreshCurrentConversationData()
    ElMessage.success('这条消息已从群精华移除。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '取消群精华失败。'))
  }
}

function buildMessagePreview(message: Message | null) {
  if (!message) {
    return ''
  }
  switch (message.contentType) {
    case 'IMAGE':
      return '[图片]'
    case 'AUDIO':
      return '[语音]'
    case 'FILE':
      return '[文件]'
    case 'RECALL':
      return '这条消息已被撤回。'
    case 'SYSTEM':
      return formatSystemMessageContent(message)
    default:
      return message.content
  }
}

function buildEnvelopePreview(message: MessageEnvelope | null) {
  if (!message) {
    return ''
  }
  switch (message.contentType) {
    case 'IMAGE':
      return '[图片]'
    case 'AUDIO':
      return '[语音]'
    case 'FILE':
      return '[文件]'
    case 'RECALL':
      return '这条消息已被撤回。'
    case 'SYSTEM':
      return message.systemMeta?.summaryText || message.content || '系统消息'
    default:
      return message.content
  }
}

function isWalletEnvelope(message: MessageEnvelope | null | undefined) {
  const kind = message?.systemMeta?.kind
  return kind === 'wallet_transfer' || kind === 'wallet_red_packet'
}

function buildNotificationTitle(conversation: Conversation, payload: MessageEnvelope) {
  if (conversation.type === 'GROUP') {
    return `${payload.sender.nickname} · ${conversation.title}`
  }
  return conversationDisplayLabel(conversation)
}

function buildNotificationBody(conversation: Conversation, payload: MessageEnvelope) {
  const preview = buildEnvelopePreview(payload)
  if (conversation.type === 'GROUP') {
    return `${payload.sender.nickname}: ${preview}`
  }
  return preview
}

function shouldSuppressConversationTone(conversationId: number) {
  if (profileForm.status === 'DO_NOT_DISTURB') {
    return true
  }
  if (mutedConversationIds.value.includes(conversationId)) {
    return true
  }
  return !document.hidden && selectedConversationId.value === conversationId
}

function shouldSuppressDesktopNotification(conversationId: number) {
  if (profileForm.status === 'DO_NOT_DISTURB' || profileForm.status === 'Q_ME') {
    return true
  }
  return shouldSuppressConversationTone(conversationId)
}

function notifyIncomingMessage(event: WsEvent) {
  if (event.type !== 'MESSAGE_CREATED') {
    return
  }
  const payload = event.payload as MessageEnvelope
  if (payload.sender.id === profile.value?.id) {
    return
  }
  const conversation = conversations.value.find((item) => item.id === event.conversationId)
  if (!conversation) {
    return
  }
  if (!shouldSuppressConversationTone(event.conversationId)) {
    void playConversationTone(event.conversationId)
  }
  if (!shouldSuppressDesktopNotification(event.conversationId)) {
    showDesktopNotification({
      title: buildNotificationTitle(conversation, payload),
      body: buildNotificationBody(conversation, payload),
      icon: payload.sender.avatarUrl ? resolveAssetUrl(payload.sender.avatarUrl) : resolveAssetUrl(conversation.avatarUrl),
      tag: `conversation-${event.conversationId}`,
    })
  }
}

function cleanupUnreadScrollTimer() {
  if (unreadScrollTimer.value !== null) {
    window.clearTimeout(unreadScrollTimer.value)
    unreadScrollTimer.value = null
  }
}

function scheduleUnreadVisibilityCheck() {
  cleanupUnreadScrollTimer()
  unreadScrollTimer.value = window.setTimeout(() => {
    void handleMessageStreamScroll()
  }, 260)
}

function unreadDividerInView() {
  if (!messageStreamRef.value || !unreadDividerRef.value) {
    return false
  }
  const streamRect = messageStreamRef.value.getBoundingClientRect()
  const dividerRect = unreadDividerRef.value.getBoundingClientRect()
  return dividerRect.top >= streamRect.top && dividerRect.bottom <= streamRect.bottom
}

async function handleMessageStreamScroll() {
  const conversationId = selectedConversationId.value
  if (!conversationId || pendingUnreadConversationId.value !== conversationId) {
    return
  }
  if (!unreadDividerInView()) {
    return
  }
  pendingUnreadConversationId.value = null
  cleanupUnreadScrollTimer()
  await markConversationRead(conversationId)
}

function syncConversationPreviewWithMessages(conversationId: number, sourceMessages = messages.value) {
  const conversation = conversations.value.find((item) => item.id === conversationId)
  if (!conversation) {
    return
  }
  if (historyFilterActive.value && selectedConversationId.value === conversationId) {
    return
  }
  const relevantMessages = sourceMessages.filter((message) => message.conversationId === conversationId)
  const latestMessage = relevantMessages[relevantMessages.length - 1] ?? null
  conversation.lastMessagePreview = latestMessage ? buildMessagePreview(latestMessage) : null
  conversation.lastMessageType = latestMessage?.contentType ?? null
  conversation.lastMessageTime = latestMessage?.sendTime ?? null
}

function applyLocalMessageRecall(conversationId: number, messageId: number) {
  const target = messages.value.find((message) => message.id === messageId)
  if (!target || target.conversationId !== conversationId) {
    return
  }
  target.recalled = true
  target.contentType = 'RECALL'
  target.content = '这条消息已被撤回。'
  syncConversationPreviewWithMessages(conversationId)
}

function applyLocalMessageDeletion(conversationId: number, messageId: number) {
  messages.value = messages.value.filter((message) => !(message.id === messageId && message.conversationId === conversationId))
  if (replyTarget.value?.id === messageId && replyTarget.value.conversationId === conversationId) {
    replyTarget.value = null
  }
  syncConversationPreviewWithMessages(conversationId)
}

function applyLocalMessageDelivered(payload: MessageDeliveryPayload) {
  const target = messages.value.find((message) => message.id === payload.messageId && message.conversationId === payload.conversationId)
  if (!target) {
    return
  }
  target.deliveryStatus = payload.message.deliveryStatus ?? 'DELIVERED'
  target.deliveredAt = payload.deliveredAt ?? payload.message.deliveredAt ?? target.deliveredAt ?? null
  target.readAt = payload.message.readAt ?? target.readAt ?? null
}

function applyLocalMessageRead(payload: MessageReadPayload) {
  messages.value.forEach((message) => {
    if (message.conversationId !== payload.conversationId || !payload.messageIds.includes(message.id)) {
      return
    }
    message.deliveryStatus = 'READ'
    message.readAt = payload.readAt
    message.deliveredAt = message.deliveredAt ?? payload.readAt
  })
}

function ensureCallSupported() {
  if (!window.isSecureContext) {
    ElMessage.error('实时通话需要 HTTPS 环境。')
    return false
  }
  if (!navigator.mediaDevices?.getUserMedia || typeof RTCPeerConnection === 'undefined') {
    ElMessage.error('当前浏览器不支持实时通话。')
    return false
  }
  return true
}

function updateCallStatus(status: string) {
  callStatusText.value = status
}

function stopCallTimer() {
  if (callTimer.value !== null) {
    window.clearInterval(callTimer.value)
    callTimer.value = null
  }
}

function clearOutgoingCallTimeout() {
  if (outgoingCallTimeoutTimer.value !== null) {
    window.clearTimeout(outgoingCallTimeoutTimer.value)
    outgoingCallTimeoutTimer.value = null
  }
}

function startCallTimer() {
  stopCallTimer()
  callElapsedSeconds.value = 0
  callTimer.value = window.setInterval(() => {
    callElapsedSeconds.value += 1
  }, 1000)
}

function markCallStarted() {
  currentCallStartedAt.value = Date.now()
}

function scheduleOutgoingCallTimeout() {
  clearOutgoingCallTimeout()
  outgoingCallTimeoutTimer.value = window.setTimeout(() => {
    if (callState.value !== 'calling') {
      return
    }
    void endCurrentCall('no_response', false)
  }, CALL_NO_RESPONSE_FALLBACK_MS)
}

function formatCallLabel(callType: CallType) {
  return callType === 'video' ? '视频通话' : '语音通话'
}

function attachRemoteAudio() {
  if (!remoteAudioRef.value) {
    return
  }
  remoteAudioRef.value.srcObject = remoteCallStream.value
  void remoteAudioRef.value.play().catch(() => {})
}

function attachLocalVideo() {
  if (!localVideoRef.value) {
    return
  }
  localVideoRef.value.srcObject = hasLocalVideoTrack.value ? localCallStream.value : null
  if (hasLocalVideoTrack.value) {
    void localVideoRef.value.play().catch(() => {})
  }
}

function attachRemoteVideo() {
  if (!remoteVideoRef.value) {
    return
  }
  remoteVideoRef.value.srcObject = hasRemoteVideoTrack.value ? remoteCallStream.value : null
  if (hasRemoteVideoTrack.value) {
    void remoteVideoRef.value.play().catch(() => {})
  }
}

async function ensureLocalCallStream(callType: CallType) {
  const currentStream = localCallStream.value
  if (currentStream) {
    attachLocalVideo()
    return {
      stream: currentStream,
      videoFallback: callType === 'video' && currentStream.getVideoTracks().length === 0,
    }
  }

  if (callType === 'voice') {
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: true,
      video: false,
    })
    localCallStream.value = stream
    attachLocalVideo()
    return { stream, videoFallback: false }
  }

  try {
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: true,
      video: true,
    })
    localCallStream.value = stream
    attachLocalVideo()
    return { stream, videoFallback: false }
  } catch {
    const fallbackStream = await navigator.mediaDevices.getUserMedia({
      audio: true,
      video: false,
    })
    localCallStream.value = fallbackStream
    attachLocalVideo()
    return { stream: fallbackStream, videoFallback: true }
  }
}

function notifyVideoFallback(context: 'caller' | 'callee') {
  if (currentCallVideoFallbackNotified.value) {
    return
  }
  currentCallVideoFallbackNotified.value = true
  ElMessage.warning(
    context === 'caller'
      ? '当前摄像头不可用，已改为仅发送语音并继续发起视频通话。'
      : '当前摄像头不可用，已改为仅发送语音并继续接听视频通话。',
  )
}

function describeIncomingCall(payload: CallInvitePayload) {
  return `${payload.fromNickname} 邀请你进行${formatCallLabel(payload.callType)}。`
}

function describeConnectingCall(peerName: string, callType: CallType) {
  return `正在连接 ${peerName} 的${formatCallLabel(callType)}...`
}

function describeCallingCall(peerName: string, callType: CallType) {
  return `正在呼叫 ${peerName}，发起${formatCallLabel(callType)}...`
}

function describeConnectedCall(peerName: string, callType: CallType) {
  return `正在与 ${peerName}${formatCallLabel(callType)}`
}

function describeConnectionLost(callType: CallType) {
  return `${formatCallLabel(callType)}已断开。`
}

function describeRejectedCall(reason: string, callType: CallType) {
  if (reason === 'busy') {
    return '对方忙线中。'
  }
  if (reason === 'offline') {
    return '对方当前不在线。'
  }
  if (reason === 'no_response') {
    return '对方暂时无响应。'
  }
  return `对方拒绝了${formatCallLabel(callType)}。`
}

function isTerminalCallResult(result?: string | null) {
  switch (result) {
    case 'completed':
    case 'offline':
    case 'no_response':
    case 'busy':
    case 'declined':
    case 'cancelled':
    case 'connection_lost':
      return true
    default:
      return false
  }
}

async function syncCallStateWithTerminalCallRecord(message?: Message | MessageEnvelope | null) {
  if (!message || callState.value === 'idle' || !currentCallConversationId.value) {
    return
  }
  if (message.conversationId !== currentCallConversationId.value) {
    return
  }
  if (message.systemMeta?.kind !== 'CALL_RECORD' || !isTerminalCallResult(message.systemMeta.result)) {
    return
  }
  const startedAt = currentCallStartedAt.value
  const messageTime = parseServerTime(message.sendTime)?.valueOf() ?? null
  if (startedAt && (!messageTime || messageTime + 1500 < startedAt)) {
    return
  }
  await endCurrentCall(message.systemMeta.result || 'ended', false)
}

function clearVideoBindings() {
  if (localVideoRef.value) {
    localVideoRef.value.srcObject = null
  }
  if (remoteVideoRef.value) {
    remoteVideoRef.value.srcObject = null
  }
}

function createPeerConnection(conversationId: number, peerName: string, callType: CallType) {
  if (peerConnection.value) {
    peerConnection.value.close()
  }
  currentCallConversationId.value = conversationId
  currentCallType.value = callType
  callPeerName.value = peerName
  pendingRemoteCandidates.value = []
  remoteCallStream.value = new MediaStream()
  attachRemoteAudio()
  attachRemoteVideo()

  const connection = new RTCPeerConnection({
    iceServers: [
      { urls: 'stun:stun.l.google.com:19302' },
      { urls: 'stun:stun1.l.google.com:19302' },
    ],
  })

  connection.onicecandidate = (event) => {
    if (!event.candidate || !socket.value || !currentCallConversationId.value || !currentCallSessionId.value) {
      return
    }
    socket.value.sendCallSignal({
      sessionId: currentCallSessionId.value,
      conversationId: currentCallConversationId.value,
      signalType: 'candidate',
      candidate: event.candidate.candidate,
      sdpMid: event.candidate.sdpMid,
      sdpMLineIndex: event.candidate.sdpMLineIndex,
    })
  }

  connection.ontrack = (event) => {
    const [stream] = event.streams
    if (stream) {
      remoteCallStream.value = stream
    } else if (remoteCallStream.value) {
      remoteCallStream.value.addTrack(event.track)
    }
    attachRemoteAudio()
    attachRemoteVideo()
  }

  connection.onconnectionstatechange = () => {
    const state = connection.connectionState
    if (state === 'connected') {
      callState.value = 'connected'
      updateCallStatus(describeConnectedCall(callPeerName.value, currentCallType.value))
      startCallTimer()
      return
    }
    if (state === 'connecting') {
      callState.value = 'connecting'
      updateCallStatus(`正在建立${formatCallLabel(currentCallType.value)}连接...`)
      return
    }
    if (state === 'disconnected' || state === 'failed' || state === 'closed') {
      if (callState.value !== 'idle') {
        const disconnectedCallType = currentCallType.value
        void endCurrentCall('connection_lost', false)
        ElMessage.warning(describeConnectionLost(disconnectedCallType))
      }
    }
  }

  peerConnection.value = connection
  return connection
}

async function preparePeerConnection(conversationId: number, peerName: string, callType: CallType) {
  const { stream, videoFallback } = await ensureLocalCallStream(callType)
  const connection = createPeerConnection(conversationId, peerName, callType)
  stream.getTracks().forEach((track) => {
    const alreadyAdded = connection.getSenders().some((sender) => sender.track?.id === track.id)
    if (!alreadyAdded) {
      connection.addTrack(track, stream)
    }
  })
  return { connection, videoFallback }
}

async function flushPendingCandidates() {
  if (!peerConnection.value || !peerConnection.value.remoteDescription) {
    return
  }
  const candidates = [...pendingRemoteCandidates.value]
  pendingRemoteCandidates.value = []
  for (const candidate of candidates) {
    await peerConnection.value.addIceCandidate(candidate)
  }
}

function cleanupCallResources() {
  stopCallTimer()
  clearOutgoingCallTimeout()
  peerConnection.value?.close()
  peerConnection.value = null
  localCallStream.value?.getTracks().forEach((track) => track.stop())
  localCallStream.value = null
  remoteCallStream.value?.getTracks().forEach((track) => track.stop())
  remoteCallStream.value = null
  if (remoteAudioRef.value) {
    remoteAudioRef.value.srcObject = null
  }
  clearVideoBindings()
  pendingRemoteCandidates.value = []
}

async function endCurrentCall(reason = 'hangup', notifyPeer = true) {
  const conversationId = currentCallConversationId.value
  if (notifyPeer && conversationId && currentCallSessionId.value && socketReady.value && socket.value?.client.connected) {
    socket.value.endCall({ sessionId: currentCallSessionId.value, conversationId, reason })
  }
  cleanupCallResources()
  pendingIncomingCall.value = null
  clearPendingCallInvite()
  currentCallSessionId.value = null
  currentCallConversationId.value = null
  currentCallType.value = 'voice'
  callPeerName.value = ''
  callState.value = 'idle'
  callStatusText.value = ''
  callElapsedSeconds.value = 0
  currentCallStartedAt.value = null
  currentCallVideoFallbackNotified.value = false
}

async function startCall(callType: CallType) {
  if (!selectedConversation.value || selectedConversation.value.type !== 'PRIVATE') {
    return
  }
  if (!ensureCallSupported()) {
    return
  }
  if (!socketReady.value || !socket.value?.client.connected) {
    ElMessage.warning('实时连接尚未就绪，请稍后再试。')
    return
  }
  const currentConversation = selectedConversation.value
  try {
    callState.value = 'calling'
    currentCallSessionId.value = null
    currentCallConversationId.value = currentConversation.id
    currentCallType.value = callType
    callPeerName.value = currentConversation.privatePeerNickname || currentConversation.title
    markCallStarted()
    scheduleOutgoingCallTimeout()
    updateCallStatus(describeCallingCall(callPeerName.value, callType))
    socket.value.inviteCall({ conversationId: currentConversation.id, callType })
  } catch (error) {
    cleanupCallResources()
    callState.value = 'idle'
    currentCallConversationId.value = null
    currentCallType.value = 'voice'
    currentCallStartedAt.value = null
    callPeerName.value = ''
    callStatusText.value = ''
    ElMessage.error(extractErrorMessage(error, '发起通话失败，请稍后重试。'))
  }
}

async function startVoiceCall() {
  await startCall('voice')
}

async function startVideoCall() {
  await startCall('video')
}

async function acceptIncomingCall() {
  if (!pendingIncomingCall.value || !socket.value) {
    return
  }
  if (!ensureCallSupported()) {
    return
  }
  try {
    const incomingCallType = pendingIncomingCall.value.callType
    callState.value = 'connecting'
    currentCallSessionId.value = pendingIncomingCall.value.sessionId
    currentCallConversationId.value = pendingIncomingCall.value.conversationId
    currentCallType.value = incomingCallType
    callPeerName.value = pendingIncomingCall.value.fromNickname
    updateCallStatus(describeConnectingCall(callPeerName.value, incomingCallType))
    const { videoFallback } = await preparePeerConnection(
      pendingIncomingCall.value.conversationId,
      pendingIncomingCall.value.fromNickname,
      incomingCallType,
    )
    if (incomingCallType === 'video' && videoFallback) {
      notifyVideoFallback('callee')
    }
    socket.value.respondCall({
      sessionId: pendingIncomingCall.value.sessionId,
      conversationId: pendingIncomingCall.value.conversationId,
      accepted: true,
      reason: 'accepted',
    })
    pendingIncomingCall.value = null
    clearPendingCallInvite()
  } catch (error) {
    await rejectIncomingCall('media_error')
    ElMessage.error(extractErrorMessage(error, '接听通话失败。'))
  }
}

async function rejectIncomingCall(reason = 'declined') {
  if (pendingIncomingCall.value && socket.value?.client.connected) {
    socket.value.respondCall({
      sessionId: pendingIncomingCall.value.sessionId,
      conversationId: pendingIncomingCall.value.conversationId,
      accepted: false,
      reason,
    })
  }
  pendingIncomingCall.value = null
  clearPendingCallInvite()
  currentCallSessionId.value = null
  callState.value = 'idle'
  currentCallConversationId.value = null
  currentCallType.value = 'voice'
  callPeerName.value = ''
  callStatusText.value = ''
  currentCallStartedAt.value = null
}

async function stageIncomingCall(payload: CallInvitePayload, shouldOpenConversation = true) {
  if (payload.fromUserId === profile.value?.id) {
    currentCallSessionId.value = payload.sessionId
    return false
  }
  if (
    pendingIncomingCall.value
    && pendingIncomingCall.value.conversationId === payload.conversationId
    && pendingIncomingCall.value.fromUserId === payload.fromUserId
  ) {
    return true
  }
  if (callState.value !== 'idle') {
    return false
  }
  pendingIncomingCall.value = payload
  currentCallSessionId.value = payload.sessionId
  savePendingCallInvite(payload)
  callState.value = 'incoming'
  currentCallConversationId.value = payload.conversationId
  currentCallType.value = payload.callType
  callPeerName.value = payload.fromNickname
  markCallStarted()
  updateCallStatus(describeIncomingCall(payload))
  if (shouldOpenConversation && selectedConversationId.value !== payload.conversationId) {
    await openConversation(payload.conversationId)
  }
  return true
}

async function hydratePendingIncomingCall() {
  const payload = readPendingCallInvite()
  if (!payload) {
    return
  }
  await stageIncomingCall(payload, selectedConversationId.value !== payload.conversationId)
}

async function handleCallInvite(payload: CallInvitePayload) {
  if (payload.fromUserId === profile.value?.id) {
    if (currentCallConversationId.value === payload.conversationId) {
      currentCallSessionId.value = payload.sessionId
    }
    return
  }
  if (
    pendingIncomingCall.value
    && pendingIncomingCall.value.conversationId === payload.conversationId
    && pendingIncomingCall.value.fromUserId === payload.fromUserId
  ) {
    return
  }
  if (callState.value !== 'idle') {
    socket.value?.respondCall({
      sessionId: payload.sessionId,
      conversationId: payload.conversationId,
      accepted: false,
      reason: 'busy',
    })
    return
  }
  await stageIncomingCall(payload)
}

async function handleCallResponse(payload: CallResponsePayload) {
  if (payload.fromUserId === profile.value?.id) {
    return
  }
  if (payload.accepted) {
    if (!currentCallConversationId.value || currentCallConversationId.value !== payload.conversationId) {
      return
    }
    clearOutgoingCallTimeout()
    currentCallSessionId.value = payload.sessionId
    const activeCallType = currentCallType.value
    try {
      const { connection, videoFallback } = await preparePeerConnection(
        payload.conversationId,
        payload.fromNickname,
        activeCallType,
      )
      if (activeCallType === 'video' && videoFallback) {
        notifyVideoFallback('caller')
      }
      const offer = await connection.createOffer({
        offerToReceiveAudio: true,
        offerToReceiveVideo: activeCallType === 'video',
      })
      await connection.setLocalDescription(offer)
      socket.value?.sendCallSignal({
        sessionId: payload.sessionId,
        conversationId: payload.conversationId,
        signalType: 'offer',
        sdp: offer.sdp,
      })
      callState.value = 'connecting'
      updateCallStatus(describeConnectingCall(payload.fromNickname, activeCallType))
    } catch (error) {
      await endCurrentCall('connection_lost', true)
      ElMessage.error(extractErrorMessage(error, activeCallType === 'video' ? '无法获取摄像头或麦克风权限。' : '无法获取麦克风权限。'))
    }
    return
  }
  const rejectedCallType = currentCallType.value
  await endCurrentCall(payload.reason || 'rejected', false)
  clearPendingCallInvite()
  const reasonText = describeRejectedCall(payload.reason || 'rejected', rejectedCallType)
  ElMessage.warning(reasonText)
}

async function handleCallSignal(payload: CallSignalPayload) {
  if (payload.fromUserId === profile.value?.id) {
    return
  }
  if (!currentCallSessionId.value) {
    currentCallSessionId.value = payload.sessionId
  }
  if (!currentCallConversationId.value || currentCallConversationId.value !== payload.conversationId) {
    currentCallConversationId.value = payload.conversationId
    callPeerName.value = payload.fromNickname
  }
  if (payload.signalType === 'candidate') {
    const candidate: RTCIceCandidateInit = {
      candidate: payload.candidate ?? '',
      sdpMid: payload.sdpMid ?? undefined,
      sdpMLineIndex: payload.sdpMLineIndex ?? undefined,
    }
    if (!peerConnection.value?.remoteDescription) {
      pendingRemoteCandidates.value.push(candidate)
      return
    }
    await peerConnection.value.addIceCandidate(candidate)
    return
  }

  if (payload.signalType === 'offer') {
    const connection = peerConnection.value
      ?? (await preparePeerConnection(payload.conversationId, payload.fromNickname, currentCallType.value)).connection
    await connection.setRemoteDescription({
      type: 'offer',
      sdp: payload.sdp ?? '',
    })
    await flushPendingCandidates()
    const answer = await connection.createAnswer()
    await connection.setLocalDescription(answer)
    socket.value?.sendCallSignal({
      sessionId: payload.sessionId,
      conversationId: payload.conversationId,
      signalType: 'answer',
      sdp: answer.sdp,
    })
    callState.value = 'connecting'
    updateCallStatus(describeConnectingCall(payload.fromNickname, currentCallType.value))
    return
  }

  if (payload.signalType === 'answer' && peerConnection.value) {
    await peerConnection.value.setRemoteDescription({
      type: 'answer',
      sdp: payload.sdp ?? '',
    })
    await flushPendingCandidates()
  }
}

async function handleCallEnded(payload: CallEndedPayload) {
  if (payload.fromUserId === profile.value?.id) {
    return
  }
  clearPendingCallInvite()
  if (!currentCallConversationId.value || currentCallConversationId.value !== payload.conversationId) {
    return
  }
  const endedCallType = currentCallType.value
  await endCurrentCall(payload.reason || 'ended', false)
  ElMessage.info(`${payload.fromNickname} 已结束${formatCallLabel(endedCallType)}。`)
}

function handlePresenceChanged(payload: PresenceChangedPayload) {
  friends.value = friends.value.map((friend) => {
    if (friend.userId !== payload.userId) {
      return friend
    }
    return {
      ...friend,
      status: payload.status,
    }
  })
  if (activeUserProfile.value?.userId === payload.userId) {
    activeUserProfile.value = {
      ...activeUserProfile.value,
      statusLabel: formatPresenceStatus(payload.status),
      statusTone: formatPresenceTone(payload.status),
    }
  }
}

async function submitFriendRequest() {
  await unwrap(api.post('/api/friends/requests', addFriendForm))
  addFriendVisible.value = false
  addFriendForm.targetUsername = ''
  addFriendForm.verifyMessage = '你好，我想添加你为好友。'
  await loadFriendRequests()
  ElMessage.success('好友申请已发送。')
}

async function createGroup() {
  try {
    const created = await unwrap<GroupSummary>(api.post('/api/groups', createGroupForm))
    groupDialogVisible.value = false
    createGroupForm.groupName = ''
    createGroupForm.groupAvatar = ''
    createGroupForm.notice = ''
    createGroupForm.memberIds = []
    await loadConversations()
    if (created.conversationId) {
      await openConversation(created.conversationId)
    }
    ElMessage.success('群聊创建成功。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '创建群聊失败。'))
  }
}

async function openGroupMembersDialog() {
  if (!selectedGroupId.value) {
    return
  }
  await Promise.all([
    loadGroupMembers(selectedGroupId.value),
    loadCurrentGroup(selectedGroupId.value),
    loadCurrentGroupCheckIn(selectedGroupId.value),
    loadCurrentGroupJoinRequests(selectedGroupId.value),
    loadIncomingGroupJoinRequests(),
  ])
  groupMembersDialogVisible.value = true
}

async function openGroupNoticeDialog() {
  if (!selectedGroupId.value) {
    return
  }
  await loadCurrentGroup(selectedGroupId.value)
  groupNoticeDialogVisible.value = true
}

async function checkInCurrentGroup() {
  if (!selectedGroupId.value) {
    return
  }
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持新的签到操作。')
    return
  }
  try {
    currentGroupCheckIn.value = await unwrap<GroupCheckInSummary>(api.post(`/api/groups/${selectedGroupId.value}/check-ins`))
    await loadConversations()
    ElMessage.success(`签到成功，已连续签到 ${currentGroupCheckIn.value.streakDays} 天。`)
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '群签到失败。'))
  }
}

function openGroupPollDialog() {
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持发起新投票。')
    return
  }
  createPollForm.question = ''
  createPollForm.options = ['', '']
  createPollForm.multipleChoice = false
  groupPollDialogVisible.value = true
}

function addPollOptionField() {
  if (createPollForm.options.length >= 6) {
    ElMessage.warning('最多添加 6 个投票选项。')
    return
  }
  createPollForm.options = [...createPollForm.options, '']
}

function removePollOptionField(index: number) {
  if (createPollForm.options.length <= 2) {
    ElMessage.warning('至少保留 2 个投票选项。')
    return
  }
  createPollForm.options = createPollForm.options.filter((_, optionIndex) => optionIndex !== index)
}

async function submitGroupPoll() {
  if (!selectedGroupId.value) {
    return
  }
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持发起新投票。')
    return
  }
  const options = createPollForm.options.map((item) => item.trim()).filter(Boolean)
  if (!createPollForm.question.trim()) {
    ElMessage.warning('请输入投票主题。')
    return
  }
  if (new Set(options).size < 2) {
    ElMessage.warning('请至少提供 2 个不重复的投票选项。')
    return
  }
  try {
    await unwrap<GroupPoll>(api.post(`/api/groups/${selectedGroupId.value}/polls`, {
      question: createPollForm.question,
      options,
      multipleChoice: createPollForm.multipleChoice,
    }))
    await loadCurrentGroupPolls(selectedGroupId.value)
    closeGroupPollDialog()
    ElMessage.success('群投票已发起。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发起群投票失败。'))
  }
}

async function voteInGroupPoll(poll: GroupPoll, optionIds: number[]) {
  if (!selectedGroupId.value) {
    return null
  }
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持新的投票操作。')
    return null
  }
  try {
    const updated = await unwrap<GroupPoll>(api.post(`/api/groups/${selectedGroupId.value}/polls/${poll.id}/vote`, { optionIds }))
    currentGroupPolls.value = currentGroupPolls.value.map((item) => item.id === updated.id ? updated : item)
    ElMessage.success('投票已提交。')
    return updated
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '提交投票失败。'))
    return null
  }
}

async function voteSingleOption(poll: GroupPoll, optionId: number) {
  await voteInGroupPoll(poll, [optionId])
}

function voteMultipleOptions(poll: GroupPoll) {
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持新的投票操作。')
    return
  }
  activeMultipleChoicePoll.value = poll
  selectedPollOptionIds.value = [...poll.myOptionIds]
  groupPollVoteDialogVisible.value = true
}

async function submitMultipleChoiceVote() {
  if (!activeMultipleChoicePoll.value) {
    return
  }
  if (!selectedPollOptionIds.value.length) {
    ElMessage.warning('请至少选择一个有效选项。')
    return
  }
  const updated = await voteInGroupPoll(activeMultipleChoicePoll.value, selectedPollOptionIds.value)
  if (!updated) {
    return
  }
  activeMultipleChoicePoll.value = updated
  selectedPollOptionIds.value = [...updated.myOptionIds]
  closeGroupPollVoteDialog()
}

function closeGroupPollVoteDialog() {
  groupPollVoteDialogVisible.value = false
  activeMultipleChoicePoll.value = null
  selectedPollOptionIds.value = []
}

function closeGroupPollDialog() {
  groupPollDialogVisible.value = false
  createPollForm.question = ''
  createPollForm.options = ['', '']
  createPollForm.multipleChoice = false
}

function closeForwardDialog() {
  forwardDialogVisible.value = false
  forwardSourceMessage.value = null
  forwardSourceMessages.value = []
  forwardDialogMode.value = 'single'
  forwardTargetConversationId.value = null
}

async function saveGroupNotice() {
  if (!selectedGroupId.value || !canManageActiveGroup.value) {
    return
  }
  const notice = groupNoticeForm.notice.trim()
  if (!notice) {
    ElMessage.warning('群公告不能为空。')
    return
  }
  savingGroupNotice.value = true
  try {
    const group = await unwrap<GroupSummary>(api.patch(`/api/groups/${selectedGroupId.value}/notice`, { notice }))
    currentGroup.value = group
    groupNoticeForm.notice = group.notice ?? ''
    groupNoticeDialogVisible.value = false
    ElMessage.success('群公告已更新。')
  } finally {
    savingGroupNotice.value = false
  }
}

async function uploadGroupAvatar(event: Event, mode: 'create' | 'current') {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) {
    return
  }
  try {
    if (!file.type.startsWith('image/')) {
      ElMessage.warning('请选择图片文件。')
      return
    }
    if (!ensureUploadableFile(file)) {
      return
    }
    groupAvatarUploadBusy.value = true
    const upload = await uploadAsset(file, 'IMAGE')
    if (mode === 'create') {
      createGroupForm.groupAvatar = upload.accessUrl
      ElMessage.success('群头像上传成功。')
      return
    }
    if (!selectedGroupId.value) {
      return
    }
    const group = await unwrap<GroupSummary>(api.patch(`/api/groups/${selectedGroupId.value}/avatar`, { groupAvatar: upload.accessUrl }))
    currentGroup.value = group
    await loadConversations()
    ElMessage.success('群头像已更新。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '上传群头像失败。'))
  } finally {
    groupAvatarUploadBusy.value = false
    input.value = ''
  }
}

async function inviteMemberToCurrentGroup() {
  if (!selectedGroupId.value || !inviteMemberId.value || !canManageActiveGroup.value) {
    return
  }
  await unwrap(api.post(`/api/groups/${selectedGroupId.value}/invite`, { userId: inviteMemberId.value }))
  inviteMemberId.value = null
  await Promise.all([loadGroupMembers(selectedGroupId.value), loadConversations()])
  ElMessage.success('成员邀请成功。')
}

async function muteMember(member: GroupMember) {
  if (!selectedGroupId.value || !canManageActiveGroup.value) {
    return
  }
  const { value } = await ElMessageBox.prompt(`请输入要禁言 ${member.nickname} 的分钟数。`, '禁言成员', {
    inputPattern: /^[1-9]\d*$/,
    inputErrorMessage: '请输入大于 0 的整数。',
    confirmButtonText: '确认禁言',
    cancelButtonText: '取消',
  })
  await unwrap(api.post(`/api/groups/${selectedGroupId.value}/mute`, {
    userId: member.userId,
    muteMinutes: Number(value),
  }))
  await loadGroupMembers(selectedGroupId.value)
  ElMessage.success('成员已被禁言。')
}

async function editGroupNickname(member: GroupMember) {
  if (!selectedGroupId.value) {
    return
  }
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前只支持查看历史记录。')
    return
  }
  const canEditOther = canManageGroup.value
  const isSelf = member.userId === profile.value?.id
  if (!isSelf && !canEditOther) {
    ElMessage.warning('只有群管理员可以修改其他成员的群昵称。')
    return
  }
  const { value } = await ElMessageBox.prompt(`请输入 ${member.nickname} 在本群的昵称。`, '修改群昵称', {
    inputValue: member.groupNickname ?? member.nickname,
    confirmButtonText: '保存',
    cancelButtonText: '取消',
  })
  await unwrap(api.patch(`/api/groups/${selectedGroupId.value}/members/nickname`, {
    userId: member.userId,
    groupNickname: value ?? '',
  }))
  await Promise.all([
    loadGroupMembers(selectedGroupId.value),
    selectedConversationId.value ? loadMessages(selectedConversationId.value, false) : Promise.resolve(),
  ])
  ElMessage.success('群昵称已更新。')
}

async function kickMember(userId: number) {
  if (!selectedGroupId.value || !canManageActiveGroup.value) {
    return
  }
  await unwrap(api.post(`/api/groups/${selectedGroupId.value}/kick`, { userId }))
  await Promise.all([loadGroupMembers(selectedGroupId.value), loadConversations(), loadIncomingGroupJoinRequests()])
  ElMessage.success('成员已移出群聊。')
}

async function approveGroupJoinRequest(requestId: number) {
  if (!selectedGroupId.value || !canManageActiveGroup.value) {
    return
  }
  await unwrap(api.post(`/api/groups/join-requests/${requestId}/approve`))
  await Promise.all([
    loadCurrentGroupJoinRequests(selectedGroupId.value),
    loadGroupMembers(selectedGroupId.value),
    loadConversations(),
    loadIncomingGroupJoinRequests(),
  ])
  ElMessage.success('已通过入群申请。')
}

async function rejectGroupJoinRequest(requestId: number) {
  if (!selectedGroupId.value || !canManageActiveGroup.value) {
    return
  }
  await unwrap(api.post(`/api/groups/join-requests/${requestId}/reject`))
  await Promise.all([
    loadCurrentGroupJoinRequests(selectedGroupId.value),
    loadIncomingGroupJoinRequests(),
  ])
  ElMessage.success('已拒绝入群申请。')
}

async function updateMemberRole(member: GroupMember, role: 'ADMIN' | 'MEMBER') {
  if (!selectedGroupId.value || !canOwnActiveGroup.value) {
    return
  }
  try {
    await unwrap(api.patch(`/api/groups/${selectedGroupId.value}/members/${member.userId}/role`, { role }))
    await loadGroupMembers(selectedGroupId.value)
    ElMessage.success(role === 'ADMIN' ? '成员已设为管理员。' : '管理员身份已取消。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '更新管理员身份失败。'))
  }
}

async function transferGroupOwner(member: GroupMember) {
  if (!selectedGroupId.value || !canOwnActiveGroup.value) {
    return
  }
  await ElMessageBox.confirm(`确定把群主转让给 ${member.groupNickname || member.nickname} 吗？转让后你会变成普通成员。`, '转让群主', {
    type: 'warning',
    confirmButtonText: '确认转让',
    cancelButtonText: '取消',
  })
  try {
    await unwrap(api.post(`/api/groups/${selectedGroupId.value}/transfer-owner`, {
      targetUserId: member.userId,
    }))
    await Promise.all([
      loadCurrentGroup(selectedGroupId.value),
      loadGroupMembers(selectedGroupId.value),
      loadConversations(),
    ])
    ElMessage.success('群主已转让。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '转让群主失败。'))
  }
}

async function disbandCurrentGroup() {
  if (!selectedGroupId.value || !canOwnActiveGroup.value) {
    return
  }
  await ElMessageBox.confirm('确定解散当前群聊吗？解散后群会保留为只读状态，成员只能查看历史消息。', '解散群聊', {
    type: 'warning',
    confirmButtonText: '确认解散',
    cancelButtonText: '取消',
  })
  try {
    await unwrap(api.post(`/api/groups/${selectedGroupId.value}/disband`))
    await Promise.all([
      loadCurrentGroup(selectedGroupId.value),
      loadGroupMembers(selectedGroupId.value),
      loadConversations(),
      loadCurrentGroupJoinRequests(selectedGroupId.value),
      loadIncomingGroupJoinRequests(),
    ])
    groupMembersDialogVisible.value = false
    ElMessage.success('群聊已解散，现在只支持查看历史消息。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '解散群聊失败。'))
  }
}

async function leaveCurrentGroup() {
  if (!selectedGroupId.value || !canLeaveCurrentGroup.value) {
    return
  }
  await ElMessageBox.confirm('确定退出这个群聊吗？', '退出群聊', { type: 'warning' })
  try {
    await unwrap(api.post(`/api/groups/${selectedGroupId.value}/leave`))
    await loadConversations()
    const nextConversationId = conversations.value[0]?.id ?? null
    if (nextConversationId) {
      await openConversation(nextConversationId)
    } else {
      selectedConversationId.value = null
      messages.value = []
      groupMembers.value = []
      currentGroup.value = null
    }
    groupMembersDialogVisible.value = false
    ElMessage.success('你已退出群聊。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '退出群聊失败。'))
  }
}

async function togglePinConversation() {
  if (!selectedConversationId.value || !selectedConversation.value) {
    return
  }
  const nextPinned = !selectedConversation.value.pinned
  try {
    await unwrap<Conversation>(api.patch(`/api/conversations/${selectedConversationId.value}/pin`, {
      pinned: nextPinned,
    }))
    await loadConversations()
    ElMessage.success(nextPinned ? '会话已置顶。' : '会话已取消置顶。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '更新会话置顶状态失败。'))
  }
}

function ensureUploadableFile(file: File | Blob, fallbackName = 'file') {
  const size = file.size
  if (size > MAX_UPLOAD_SIZE) {
    ElMessage.error(`"${'name' in file ? file.name : fallbackName}" 超过了 10MB 上传限制。`)
    return false
  }
  return true
}

async function uploadFiles(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) {
    return
  }
  try {
    await uploadAndSendFile(file)
  } finally {
    input.value = ''
  }
}

async function uploadAndSendFile(file: File) {
  if (!ensureCanSendMessage()) {
    return
  }
  if (!ensureUploadableFile(file)) {
    return
  }
  const contentType: ContentType = file.type.startsWith('image/')
    ? 'IMAGE'
    : file.type.startsWith('audio/')
      ? 'AUDIO'
      : 'FILE'
  const upload = await uploadAsset(file, contentType)
  await sendMessagePayload(upload.accessUrl, contentType)
}

async function sendImageBlob(blob: Blob, fileName: string) {
  if (!ensureCanSendMessage()) {
    return
  }
  const file = new File([blob], fileName, { type: blob.type || 'image/png' })
  if (!ensureUploadableFile(file, fileName)) {
    return
  }
  const upload = await uploadAsset(file, 'IMAGE')
  await sendMessagePayload(upload.accessUrl, 'IMAGE')
}

async function uploadAsset(file: File | Blob, contentType: ContentType, durationSeconds?: number) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('contentType', contentType)
  if (durationSeconds) {
    formData.append('durationSeconds', String(durationSeconds))
  }
  return unwrap<FileUpload>(api.post('/api/files/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  }))
}

function cleanupRecorder() {
  if (recordStopTimer.value !== null) {
    window.clearTimeout(recordStopTimer.value)
    recordStopTimer.value = null
  }
}

function resolveRecordingMimeType() {
  if (typeof MediaRecorder === 'undefined') {
    return null
  }
  const candidates = [
    'audio/webm;codecs=opus',
    'audio/webm',
    'audio/ogg;codecs=opus',
    'audio/mp4',
  ]
  return candidates.find((candidate) => MediaRecorder.isTypeSupported(candidate)) ?? ''
}

function resolveRecordingExtension(mimeType: string) {
  if (mimeType.includes('ogg')) {
    return 'ogg'
  }
  if (mimeType.includes('mp4')) {
    return 'm4a'
  }
  return 'webm'
}

async function toggleRecording() {
  if (recording.value) {
    mediaRecorder.value?.stop()
    return
  }
  if (!ensureCanSendMessage()) {
    return
  }
  if (!window.isSecureContext) {
    ElMessage.error('浏览器录音通常需要 HTTPS 或 localhost 环境。')
    return
  }
  if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
    ElMessage.error('当前浏览器不支持麦克风录音。')
    return
  }
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
    recordChunks.value = []
    recordStartedAt.value = Date.now()
    const mimeType = resolveRecordingMimeType()
    if (mimeType === null) {
      ElMessage.error('当前浏览器不支持麦克风录音。')
      stream.getTracks().forEach((track) => track.stop())
      return
    }
    const recorder = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream)
    mediaRecorder.value = recorder
    recorder.ondataavailable = (event) => {
      if (event.data.size > 0) {
        recordChunks.value.push(event.data)
      }
    }
    recorder.onstop = async () => {
      cleanupRecorder()
      recording.value = false
      const durationSeconds = Math.min(60, Math.round((Date.now() - recordStartedAt.value) / 1000))
      const finalMimeType = recorder.mimeType || mimeType || 'audio/webm'
      const extension = resolveRecordingExtension(finalMimeType)
      const blob = new Blob(recordChunks.value, { type: finalMimeType })
      const audioFile = new File([blob], `voice-${Date.now()}.${extension}`, { type: finalMimeType })
      stream.getTracks().forEach((track) => track.stop())
      try {
        if (!ensureUploadableFile(audioFile)) {
          return
        }
        const upload = await uploadAsset(audioFile, 'AUDIO', durationSeconds)
        await sendMessagePayload(upload.accessUrl, 'AUDIO')
      } catch (error) {
        ElMessage.error(extractErrorMessage(error, '语音上传失败，请重试。'))
      }
    }
    recorder.start()
    recording.value = true
    recordStopTimer.value = window.setTimeout(() => {
      if (recording.value) {
        ElMessage.warning('录音已在 60 秒后自动停止。')
        recorder.stop()
      }
    }, RECORD_LIMIT_MS)
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '麦克风权限被拒绝。'))
  }
}

async function refreshConversationAfterMessageMutation(conversationId: number) {
  await Promise.all([
    selectedConversationId.value === conversationId ? loadMessages(conversationId, false) : Promise.resolve(),
    loadConversations(),
  ])
}

async function recallMessage(message: Message) {
  const conversationId = message.conversationId
  if (!conversationId) {
    return
  }
  if (selectedConversation.value?.type === 'GROUP' && isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持修改历史消息。')
    return
  }
  try {
    await unwrap(api.post(`/api/messages/${message.id}/recall`, null, {
      params: { conversationId },
    }))
    applyLocalMessageRecall(conversationId, message.id)
    await refreshConversationAfterMessageMutation(conversationId)
    ElMessage.success('消息已撤回。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '撤回消息失败。'))
  }
}

async function deleteMessage(message: Message) {
  const conversationId = message.conversationId
  if (!conversationId) {
    return
  }
  if (selectedConversation.value?.type === 'GROUP' && isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持修改历史消息。')
    return
  }
  try {
    await unwrap(api.delete(`/api/messages/${message.id}`, {
      params: { conversationId },
    }))
    applyLocalMessageDeletion(conversationId, message.id)
    await refreshConversationAfterMessageMutation(conversationId)
    ElMessage.success('消息已删除。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '删除消息失败。'))
  }
}

async function deleteSelectedMessages() {
  if (!selectedBatchMessages.value.length) {
    ElMessage.warning('请先选择要删除的消息。')
    return
  }
  if (selectedConversation.value?.type === 'GROUP' && isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持修改历史消息。')
    return
  }
  await ElMessageBox.confirm(`确定删除已选中的 ${selectedBatchMessages.value.length} 条消息吗？`, '批量删除消息', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  })
  const targets = [...selectedBatchMessages.value]
  let successCount = 0
  const failedMessageIds: number[] = []
  for (const message of targets) {
    try {
      await unwrap(api.delete(`/api/messages/${message.id}`, {
        params: { conversationId: message.conversationId },
      }))
      applyLocalMessageDeletion(message.conversationId, message.id)
      successCount += 1
    } catch {
      failedMessageIds.push(message.id)
    }
  }
  try {
    if (selectedConversationId.value) {
      await refreshConversationAfterMessageMutation(selectedConversationId.value)
    } else {
      await loadConversations()
    }
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '刷新聊天记录失败。'))
    return
  }
  if (!failedMessageIds.length) {
    exitMultiSelectMode()
    ElMessage.success(`已删除 ${successCount} 条消息。`)
    return
  }
  selectedMessageIds.value = failedMessageIds
  multiSelectMode.value = failedMessageIds.length > 0
  if (!successCount) {
    ElMessage.error('批量删除未成功，请稍后重试。')
    return
  }
  ElMessage.warning(`已删除 ${successCount} 条消息，另有 ${failedMessageIds.length} 条删除失败。`)
}

async function clearCurrentConversation() {
  if (!selectedConversationId.value || !selectedConversation.value) {
    return
  }
  if (selectedConversation.value.type === 'GROUP' && isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前不支持清理历史消息。')
    return
  }
  await ElMessageBox.confirm(`确定清理“${selectedConversation.value.title}”中的聊天记录吗？`, '清理聊天记录', {
    type: 'warning',
    confirmButtonText: '清理',
    cancelButtonText: '取消',
  })
  try {
    await unwrap(api.delete(`/api/messages/conversations/${selectedConversationId.value}`))
    await loadMessages(selectedConversationId.value, false)
    syncConversationPreviewWithMessages(selectedConversationId.value)
    await loadConversations()
    ElMessage.success('聊天记录已清理。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '清理聊天记录失败。'))
  }
}

async function markConversationRead(conversationId: number) {
  const lastReadMessageId = messages.value[messages.value.length - 1]?.id
  const conversation = conversations.value.find((item) => item.id === conversationId)
  const dividerIndex = selectedConversationId.value === conversationId ? unreadDividerIndex() : -1
  if (dividerIndex >= 0) {
    unreadDividerFadeConversationId.value = conversationId
    unreadDividerFadeIndex.value = dividerIndex
    cleanupUnreadDividerFadeTimer()
    unreadDividerFadeTimer.value = window.setTimeout(() => {
      unreadDividerFadeConversationId.value = null
      unreadDividerFadeIndex.value = -1
      unreadDividerFadeTimer.value = null
    }, 420)
  }
  if (conversation) {
    conversation.unreadCount = 0
  }
  if (pendingUnreadConversationId.value === conversationId) {
    pendingUnreadConversationId.value = null
  }
  cleanupUnreadScrollTimer()
  if (socketReady.value && socket.value?.client.connected) {
    socket.value.markRead({ conversationId, lastReadMessageId })
  }
  await unwrap(api.post(`/api/conversations/${conversationId}/read`))
  await loadConversations()
}

async function saveProfile() {
  const previousStatus = authStore.user?.status ?? profileForm.status
  const data = await unwrap<AuthUser>(api.patch('/api/users/me', profileForm))
  authStore.setUser(data)
  resetProfileForm(data)
  localStorage.setItem(`im-user-status:${data.id}`, profileForm.status)
  syncUnreadAttention(profileForm.status)
  if (previousStatus !== data.status) {
    await Promise.all([loadFriends(), loadConversations()])
  }
  profileDialogVisible.value = false
  void router.replace({ query: { ...route.query, dialog: undefined } })
  ElMessage.success('个人资料已更新。')
}

async function changePresenceStatus(status: UserPresenceStatus, showToast = true) {
  profileForm.status = status
  const data = await unwrap<AuthUser>(api.patch('/api/users/me', { status }))
  authStore.setUser(data)
  localStorage.setItem(`im-user-status:${data.id}`, status)
  syncUnreadAttention(status)
  if (showToast) {
    ElMessage.success(`状态已切换为${statusOptions.find((item) => item.value === status)?.label || '新状态'}。`)
  }
  await Promise.all([loadFriends(), loadConversations()])
}

async function handleProfileAvatarUpload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) {
    return
  }
  try {
    if (!file.type.startsWith('image/')) {
      ElMessage.warning('请选择图片文件。')
      return
    }
    if (!ensureUploadableFile(file)) {
      return
    }
    const upload = await uploadAsset(file, 'IMAGE')
    profileForm.avatarUrl = upload.accessUrl
    ElMessage.success('头像上传成功。')
  } finally {
    input.value = ''
  }
}

function closeProfileDialog() {
  resetProfileForm()
  profileDialogVisible.value = false
  void router.replace({ query: { ...route.query, dialog: undefined } })
}

function renderMessageContent(message: Message) {
  if (message.contentType === 'IMAGE') {
    return 'image'
  }
  if (message.contentType === 'AUDIO') {
    return 'audio'
  }
  if (message.contentType === 'FILE') {
    return 'file'
  }
  return 'text'
}

function formatDeliveryStatus(message: Message) {
  if (message.sender.id !== profile.value?.id || selectedConversation.value?.type !== 'PRIVATE') {
    return ''
  }
  if (message.readAt) {
    return `已读 ${formatClockTime(message.readAt)}`
  }
  if (message.deliveredAt || message.deliveryStatus === 'DELIVERED') {
    const time = message.deliveredAt ? ` ${formatClockTime(message.deliveredAt)}` : ''
    return `已送达${time}`
  }
  if (message.deliveryStatus === 'SENT') {
    return '已发送'
  }
  return ''
}

function escapeHtml(value: string) {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
}

function normalizeExportContent(message: Message) {
  switch (message.contentType) {
    case 'IMAGE':
      return `[图片] ${resolveAssetUrl(message.content)}`
    case 'AUDIO':
      return `[语音] ${resolveAssetUrl(message.content)}`
    case 'FILE':
      return `[文件] ${resolveAssetUrl(message.content)}`
    case 'RECALL':
      return '[消息已撤回]'
    case 'SYSTEM':
      return formatSystemMessageContent(message)
    default:
      return message.content
  }
}

function buildExportFilename(format: ExportFormat) {
  const title = (selectedConversation.value?.title || 'chat-history')
    .replace(/[\\/:*?"<>|]+/g, '-')
    .trim()
  const timestamp = dayjs().format('YYYYMMDD-HHmmss')
  return `${title || 'chat-history'}-${timestamp}.${format}`
}

async function fetchMessagesForExport() {
  if (!selectedConversationId.value) {
    return [] as Message[]
  }
  return await unwrap<Message[]>(api.get(`/api/messages/conversations/${selectedConversationId.value}`, {
    params: buildMessageQueryParams(5000),
  }))
}

function downloadExportFile(format: ExportFormat, content: string, mimeType: string) {
  const blob = new Blob([content], { type: mimeType })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = buildExportFilename(format)
  anchor.click()
  URL.revokeObjectURL(url)
}

function exportMessagesAsText(items: Message[]) {
  const lines = items.map((message) => `[${formatServerTime(message.sendTime, 'YYYY-MM-DD HH:mm:ss')}] ${message.sender.nickname}: ${normalizeExportContent(message)}`)
  downloadExportFile('txt', lines.join('\n'), 'text/plain;charset=utf-8')
}

function exportMessagesAsJson(items: Message[]) {
  downloadExportFile('json', JSON.stringify(items, null, 2), 'application/json;charset=utf-8')
}

function exportMessagesAsHtml(items: Message[]) {
  const title = escapeHtml(selectedConversation.value?.title || '聊天记录')
  const body = items
    .map((message) => {
      const content = renderMessageContent(message)
      if (content === 'image') {
        return `<article><header><strong>${escapeHtml(message.sender.nickname)}</strong><span>${escapeHtml(formatServerTime(message.sendTime, 'YYYY-MM-DD HH:mm:ss'))}</span></header><p><img src="${escapeHtml(resolveAssetUrl(message.content))}" alt="image" style="max-width:240px;border-radius:14px;" /></p></article>`
      }
      if (content === 'audio') {
        return `<article><header><strong>${escapeHtml(message.sender.nickname)}</strong><span>${escapeHtml(formatServerTime(message.sendTime, 'YYYY-MM-DD HH:mm:ss'))}</span></header><p><audio controls src="${escapeHtml(resolveAssetUrl(message.content))}"></audio></p></article>`
      }
      if (content === 'file') {
        return `<article><header><strong>${escapeHtml(message.sender.nickname)}</strong><span>${escapeHtml(formatServerTime(message.sendTime, 'YYYY-MM-DD HH:mm:ss'))}</span></header><p><a href="${escapeHtml(resolveAssetUrl(message.content))}" target="_blank" rel="noreferrer">下载文件</a></p></article>`
      }
      return `<article><header><strong>${escapeHtml(message.sender.nickname)}</strong><span>${escapeHtml(formatServerTime(message.sendTime, 'YYYY-MM-DD HH:mm:ss'))}</span></header><p>${escapeHtml(normalizeExportContent(message))}</p></article>`
    })
    .join('')
  const html = `<!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8" /><title>${title}</title><style>body{font-family:"PingFang SC","Microsoft YaHei",sans-serif;padding:24px;background:#f4f7fb;color:#1b2735}main{max-width:960px;margin:0 auto;background:#fff;border-radius:24px;padding:24px}article{padding:16px 0;border-bottom:1px solid #e5ecf4}header{display:flex;justify-content:space-between;gap:12px;margin-bottom:8px}p{white-space:pre-wrap;word-break:break-word;margin:0}span{color:#6c7b8e;font-size:12px}</style></head><body><main><h1>${title}</h1>${body}</main></body></html>`
  downloadExportFile('html', html, 'text/html;charset=utf-8')
}

async function handleHistoryExportCommand(command: ExportFormat) {
  if (!selectedConversationId.value) {
    ElMessage.warning('请先选择一个会话。')
    return
  }
  importingHistory.value = true
  try {
    const exportMessages = await fetchMessagesForExport()
    if (!exportMessages.length) {
      ElMessage.warning('当前会话没有可导出的聊天记录。')
      return
    }
    if (command === 'json') {
      exportMessagesAsJson(exportMessages)
    } else if (command === 'html') {
      exportMessagesAsHtml(exportMessages)
    } else {
      exportMessagesAsText(exportMessages)
    }
    ElMessage.success(`已导出 ${exportMessages.length} 条聊天记录。`)
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '导出聊天记录失败。'))
  } finally {
    importingHistory.value = false
  }
}

function logout() {
  disconnectSocket()
  authStore.logout()
  router.push('/login')
}

function connectSocket() {
  if (!authStore.token) {
    return
  }
  disconnectSocket()
  const chatSocket = createChatSocket(authStore.token)
  chatSocket.connect(() => {
    socketReady.value = true
    chatSocket.subscribePresence(handleSocketEvent)
    chatSocket.subscribeUser(handleUserSocketEvent)
    resubscribeConversations(chatSocket)
  })
  socket.value = chatSocket
}

function disconnectSocket() {
  socketReady.value = false
  conversationSubscriptions.forEach((subscription) => subscription.unsubscribe())
  conversationSubscriptions.clear()
  socket.value?.disconnect()
  socket.value = null
}

function resubscribeConversations(overrideSocket?: ChatSocket) {
  const currentSocket = overrideSocket ?? socket.value
  if (!currentSocket || (!socketReady.value && !overrideSocket)) {
    return
  }
  conversationSubscriptions.forEach((subscription) => subscription.unsubscribe())
  conversationSubscriptions.clear()
  conversations.value.forEach((conversation) => {
    const subscription = currentSocket.subscribeConversation(conversation.id, handleSocketEvent)
    conversationSubscriptions.set(conversation.id, subscription)
  })
}

async function handleSocketEvent(event: WsEvent) {
  if (event.type === 'CALL_INVITE') {
    await handleCallInvite(event.payload as CallInvitePayload)
    return
  }
  if (event.type === 'CALL_RESPONSE') {
    await handleCallResponse(event.payload as CallResponsePayload)
    return
  }
  if (event.type === 'CALL_SIGNAL') {
    await handleCallSignal(event.payload as CallSignalPayload)
    return
  }
  if (event.type === 'CALL_ENDED') {
    await handleCallEnded(event.payload as CallEndedPayload)
    return
  }
  if (event.type === 'TYPING') {
    handleTypingEvent(event.payload as TypingPayload)
    return
  }
  if (event.type === 'MENTIONED') {
    lastMentionedAt.value = new Date().toISOString()
    ElMessage.warning('你在会话中被 @ 了。')
  }
  if (event.type === 'PRESENCE_CHANGED') {
    handlePresenceChanged(event.payload as PresenceChangedPayload)
    return
  }
  if (
    event.type === 'MESSAGE_RECALLED'
    && selectedConversationId.value
    && event.conversationId === selectedConversationId.value
  ) {
    const payload = event.payload as MessageRecalledPayload
    if (payload.recalled) {
      applyLocalMessageRecall(payload.conversationId, payload.messageId)
    }
  }
  if (
    event.type === 'MESSAGE_DELIVERED'
    && selectedConversationId.value
    && event.conversationId === selectedConversationId.value
  ) {
    applyLocalMessageDelivered(event.payload as MessageDeliveryPayload)
  }
  if (
    event.type === 'MESSAGE_READ'
    && selectedConversationId.value
    && event.conversationId === selectedConversationId.value
  ) {
    applyLocalMessageRead(event.payload as MessageReadPayload)
  }
  if (event.type === 'MESSAGE_CREATED') {
    await syncCallStateWithTerminalCallRecord(event.payload as MessageEnvelope)
  }
  notifyIncomingMessage(event)
  await loadConversations()
  if (event.type === 'MESSAGE_CREATED' && isWalletEnvelope(event.payload as MessageEnvelope)) {
    await loadWalletSnapshot().catch(() => {})
  }
  if (selectedConversationId.value && !selectedConversation.value) {
    const fallbackConversationId = conversations.value[0]?.id ?? null
    if (fallbackConversationId) {
      await openConversation(fallbackConversationId)
    } else {
      selectedConversationId.value = null
      messages.value = []
      groupMembers.value = []
      currentGroup.value = null
      currentGroupCheckIn.value = null
      currentGroupEssences.value = []
      replyTarget.value = null
    }
    return
  }
  if (event.type === 'CONVERSATION_UPDATED' && selectedGroupId.value) {
    await Promise.all([
      loadGroupMembers(selectedGroupId.value),
      loadCurrentGroup(selectedGroupId.value),
      loadCurrentGroupCheckIn(selectedGroupId.value),
      loadCurrentGroupPolls(selectedGroupId.value),
      loadCurrentGroupEssences(selectedGroupId.value),
    ])
  }
  if (selectedConversationId.value && event.conversationId === selectedConversationId.value) {
    await refreshCurrentConversationData()
    if (event.type === 'MESSAGE_CREATED' && !document.hidden && Date.now() - conversationJustOpenedAt.value > 150) {
      await markConversationRead(selectedConversationId.value)
    }
  }
}

async function handleUserSocketEvent(event: WsEvent) {
  if (event.type === 'CALL_INVITE') {
    await handleCallInvite(event.payload as CallInvitePayload)
    return
  }
  if (event.type === 'CALL_RESPONSE') {
    await handleCallResponse(event.payload as CallResponsePayload)
    return
  }
  if (event.type === 'CALL_SIGNAL') {
    await handleCallSignal(event.payload as CallSignalPayload)
    return
  }
  if (event.type === 'CALL_ENDED') {
    await handleCallEnded(event.payload as CallEndedPayload)
    return
  }
  if (event.type === 'MENTIONED') {
    lastMentionedAt.value = new Date().toISOString()
    ElMessage.warning('你在会话中被 @ 了。')
  }
}

function handleDragEnter() {
  if (selectedConversation.value) {
    isDragOver.value = true
  }
}

function handleDragLeave(event: DragEvent) {
  const target = event.currentTarget as HTMLElement | null
  const related = event.relatedTarget as Node | null
  if (!target || !related || !target.contains(related)) {
    isDragOver.value = false
  }
}

function handleDragOver(event: DragEvent) {
  if (!selectedConversation.value) {
    return
  }
  event.preventDefault()
  isDragOver.value = true
}

async function handleDrop(event: DragEvent) {
  event.preventDefault()
  isDragOver.value = false
  if (!selectedConversation.value) {
    return
  }
  const files = Array.from(event.dataTransfer?.files ?? [])
  const image = files.find((file) => file.type.startsWith('image/'))
  if (!image) {
    return
  }
  await uploadAndSendFile(image)
}

async function handlePaste(event: ClipboardEvent) {
  if (!selectedConversation.value) {
    return
  }
  const items = Array.from(event.clipboardData?.items ?? [])
  const imageItem = items.find((item) => item.type.startsWith('image/'))
  if (!imageItem) {
    return
  }
  const blob = imageItem.getAsFile()
  if (!blob) {
    return
  }
  event.preventDefault()
  await sendImageBlob(blob, `paste-${Date.now()}.png`)
}

function ensureCanSendMessage() {
  if (isCurrentGroupDisbanded.value) {
    ElMessage.warning('群聊已解散，当前只支持查看历史消息。')
    return false
  }
  if (isMutedInCurrentGroup.value) {
    ElMessage.warning(muteBannerText.value || '你当前在该群中被禁言。')
    return false
  }
  return true
}

function setReplyTarget(message: Message) {
  replyTarget.value = message
}

function clearReplyTarget() {
  replyTarget.value = null
}

function openForwardDialog(message: Message) {
  forwardDialogMode.value = 'single'
  forwardSourceMessage.value = message
  forwardSourceMessages.value = [message]
  forwardTargetConversationId.value = null
  forwardDialogVisible.value = true
}

async function confirmForwardMessage() {
  if (!forwardTargetConversationId.value) {
    return
  }
  const targetConversationId = forwardTargetConversationId.value
  try {
    const currentMode = forwardDialogMode.value
    const currentBatchCount = forwardSourceMessages.value.length
    if (currentMode === 'single') {
      if (!forwardSourceMessage.value) {
        return
      }
      const payload = resolveForwardPayload(forwardSourceMessage.value)
      await unwrap<Message>(api.post('/api/messages', {
        conversationId: targetConversationId,
        contentType: payload.contentType,
        content: payload.content,
        atUserIds: [],
        replyToMessageId: null,
      }))
    } else if (currentMode === 'merge') {
      if (!forwardSourceMessages.value.length) {
        return
      }
      if (!ensureMergedForwardContentWithinLimit(forwardSourceMessages.value)) {
        return
      }
      await unwrap<Message>(api.post('/api/messages', {
        conversationId: targetConversationId,
        contentType: 'TEXT',
        content: buildMergedForwardContent(forwardSourceMessages.value),
        atUserIds: [],
        replyToMessageId: null,
      }))
    } else {
      if (!forwardSourceMessages.value.length) {
        return
      }
      for (const message of forwardSourceMessages.value) {
        const payload = resolveForwardPayload(message)
        await unwrap<Message>(api.post('/api/messages', {
          conversationId: targetConversationId,
          contentType: payload.contentType,
          content: payload.content,
          atUserIds: [],
          replyToMessageId: null,
        }))
      }
    }
    closeForwardDialog()
    if (multiSelectMode.value) {
      exitMultiSelectMode()
    }
    ElMessage.success(currentMode === 'single' ? '消息已转发。' : `已转发 ${currentBatchCount} 条消息。`)
    if (targetConversationId === selectedConversationId.value) {
      await refreshCurrentConversationData()
    }
    await loadConversations()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '转发消息失败。'))
  }
}

function formatReplyPreview(message: Message) {
  if (!message.replyTo) {
    return ''
  }
  return `${message.replyTo.senderNickname}: ${message.replyTo.contentPreview}`
}

function handleComposerKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter') {
    return
  }
  const target = event.target as HTMLTextAreaElement | null
  if (event.ctrlKey || event.metaKey) {
    event.preventDefault()
    const start = target?.selectionStart ?? composer.value.length
    const end = target?.selectionEnd ?? composer.value.length
    composer.value = `${composer.value.slice(0, start)}\n${composer.value.slice(end)}`
    window.requestAnimationFrame(() => {
      if (target) {
        target.selectionStart = start + 1
        target.selectionEnd = start + 1
      }
    })
    syncComposerDraftState()
    return
  }
  event.preventDefault()
  void sendTextMessage()
}

function syncComposerDraftState() {
  publishTyping(Boolean(composer.value.trim()))
  if (selectedConversationId.value) {
    upsertConversationDraftState(selectedConversationId.value, composer.value)
  }
  scheduleDraftSave()
}

function handleComposerInput() {
  syncComposerDraftState()
}

function syncCurrentConversationDraftLocally() {
  if (!selectedConversationId.value) {
    return
  }
  upsertConversationDraftState(selectedConversationId.value, composer.value)
}

function handleBeforeUnload() {
  syncCurrentConversationDraftLocally()
}

function handlePageHide() {
  syncCurrentConversationDraftLocally()
}

function handleVisibilityChange() {
  if (!document.hidden) {
    return
  }
  syncCurrentConversationDraftLocally()
  if (selectedConversationId.value) {
    void flushConversationDraft(selectedConversationId.value).catch(() => {})
  }
}

function openTransferDialog() {
  transferForm.amountText = ''
  transferForm.remark = ''
  transferDialogVisible.value = true
}

function openRedPacketDialog() {
  redPacketForm.amountText = ''
  redPacketForm.totalCount = selectedConversation.value?.type === 'GROUP' ? 2 : 1
  redPacketForm.distributionType = selectedConversation.value?.type === 'GROUP' ? 'FIXED' : 'FIXED'
  redPacketDialogVisible.value = true
}

async function submitTransfer() {
  if (!selectedConversationId.value || selectedConversation.value?.type !== 'PRIVATE') {
    return
  }
  const amount = Math.round(Number(transferForm.amountText) * 100)
  if (!amount) {
    ElMessage.warning('请输入转账金额。')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认向 ${conversationDisplayLabel(selectedConversation.value)} 转账 ${formatMoney(amount)} 元吗？`,
      '确认转账',
      {
        confirmButtonText: '确认发送',
        cancelButtonText: '再想想',
        type: 'warning',
      },
    )
    await unwrap(api.post('/api/wallet/transfers', {
      conversationId: selectedConversationId.value,
      recipientUserId: selectedConversation.value.privatePeerUserId,
      amount,
      remark: transferForm.remark,
    }))
    transferDialogVisible.value = false
    await Promise.all([refreshCurrentConversationData(), loadConversations(), loadWalletSnapshot()])
    ElMessage.success('转账消息已发送。')
  } catch (error) {
    if (error === 'cancel' || error === 'close') {
      return
    }
    ElMessage.error(extractErrorMessage(error, '发送转账失败。'))
  }
}

async function submitRedPacket() {
  if (!selectedConversationId.value || !selectedConversation.value) {
    return
  }
  const amount = Math.round(Number(redPacketForm.amountText) * 100)
  if (!amount) {
    ElMessage.warning('请输入红包金额。')
    return
  }
  try {
    if (selectedConversation.value.type === 'PRIVATE') {
      await ElMessageBox.confirm(
        `确认向 ${conversationDisplayLabel(selectedConversation.value)} 发送 ${formatMoney(amount)} 元红包吗？`,
        '确认红包',
        {
          confirmButtonText: '确认发送',
          cancelButtonText: '再想想',
          type: 'warning',
        },
      )
    }
    await unwrap(api.post('/api/wallet/red-packets', {
      conversationId: selectedConversationId.value,
      totalAmount: amount,
      totalCount: selectedConversation.value.type === 'GROUP' ? redPacketForm.totalCount : 1,
      distributionType: selectedConversation.value.type === 'GROUP' ? redPacketForm.distributionType : 'FIXED',
    }))
    redPacketDialogVisible.value = false
    await Promise.all([refreshCurrentConversationData(), loadConversations(), loadWalletSnapshot()])
    ElMessage.success('红包消息已发送。')
  } catch (error) {
    if (error === 'cancel' || error === 'close') {
      return
    }
    ElMessage.error(extractErrorMessage(error, '发送红包失败。'))
  }
}

function isWalletTransferMessage(message: Message) {
  return message.systemMeta?.kind === 'wallet_transfer'
}

function isWalletRedPacketMessage(message: Message) {
  return message.systemMeta?.kind === 'wallet_red_packet'
}

function isWalletSystemMessage(message: Message) {
  return isWalletTransferMessage(message) || isWalletRedPacketMessage(message)
}

function walletActionLabel(message: Message) {
  return isWalletTransferMessage(message) ? '领取转账' : '领取红包'
}

function walletStatusLabel(message: Message) {
  const status = message.systemMeta?.orderStatus
  switch (status) {
    case 'CLAIMED':
      return '已领取'
    case 'PARTIAL':
      return '部分领取'
    case 'REFUNDED':
      return '已退回'
    default:
      return '待领取'
  }
}

function walletAmountLabel(message: Message) {
  if (isWalletTransferMessage(message)) {
    return `${formatMoney(message.systemMeta?.amount)} 元`
  }
  const totalAmount = message.systemMeta?.totalAmount ?? message.systemMeta?.amount
  const totalCount = message.systemMeta?.totalCount ?? 1
  const distributionLabel = message.systemMeta?.distributionType === 'RANDOM' ? '拼手气红包' : '红包'
  if (!totalAmount) {
    return distributionLabel
  }
  return `${distributionLabel} ${formatMoney(totalAmount)} 元 / ${totalCount} 份`
}

function walletProgressLabel(message: Message) {
  if (!isWalletRedPacketMessage(message)) {
    return ''
  }
  const claimedCount = message.systemMeta?.claimedCount ?? 0
  const totalCount = message.systemMeta?.totalCount ?? 0
  if (!totalCount) {
    return ''
  }
  return `已领取 ${claimedCount}/${totalCount}`
}

function walletExpiryLabel(message: Message) {
  const expiresAt = message.systemMeta?.expiresAt
  if (!expiresAt) {
    return ''
  }
  return `5 分钟内有效，${formatServerTime(expiresAt, 'MM-DD HH:mm')} 截止`
}

function walletMessageHint(message: Message) {
  if (message.systemMeta?.claimHint) {
    return message.systemMeta.claimHint
  }
  if (isWalletRedPacketMessage(message) && message.systemMeta?.kingNickname && message.systemMeta?.orderStatus === 'CLAIMED') {
    return `手气王：${message.systemMeta.kingNickname}`
  }
  return ''
}

function walletStatusTone(message: Message) {
  const status = message.systemMeta?.orderStatus
  switch (status) {
    case 'CLAIMED':
      return 'success'
    case 'PARTIAL':
      return 'warning'
    case 'REFUNDED':
      return 'muted'
    default:
      return 'pending'
  }
}

function canClaimWalletMessage(message: Message) {
  const status = message.systemMeta?.orderStatus
  if (!status || !['PENDING_CLAIM', 'PARTIAL'].includes(status)) {
    return false
  }
  if (isWalletTransferMessage(message)) {
    return message.sender.id !== profile.value?.id
  }
  if (selectedConversation.value?.type === 'PRIVATE') {
    return message.sender.id !== profile.value?.id
  }
  return true
}

function canOpenWalletDetail(message: Message) {
  return isWalletRedPacketMessage(message)
}

async function claimWalletMessage(message: Message) {
  const orderId = message.systemMeta?.orderId
  if (!orderId) {
    return
  }
  try {
    if (isWalletTransferMessage(message)) {
      await unwrap(api.post(`/api/wallet/transfers/${orderId}/claim`))
    } else {
      await unwrap(api.post(`/api/wallet/red-packets/${orderId}/claim`))
    }
    await Promise.all([refreshCurrentConversationData(), loadConversations(), loadWalletSnapshot()])
    if (isWalletRedPacketMessage(message)) {
      await openRedPacketDetail(message)
    }
    ElMessage.success(isWalletTransferMessage(message) ? '转账已领取。' : '红包领取成功。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '领取失败。'))
  }
}

async function openRedPacketDetail(message: Message) {
  const orderId = message.systemMeta?.orderId
  if (!orderId) {
    return
  }
  try {
    activeRedPacketDetail.value = await unwrap<RedPacketDetail>(api.get(`/api/wallet/red-packets/${orderId}`))
    redPacketDetailDialogVisible.value = true
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载红包详情失败。'))
  }
}

function publishTyping(typing: boolean) {
  if (!selectedConversationId.value || !socketReady.value || !socket.value?.client.connected) {
    return
  }
  socket.value.updateTyping({ conversationId: selectedConversationId.value, typing })
  if (typingStopTimer.value !== null) {
    window.clearTimeout(typingStopTimer.value)
    typingStopTimer.value = null
  }
  if (typing) {
    typingStopTimer.value = window.setTimeout(() => {
      if (selectedConversationId.value) {
        socket.value?.updateTyping({ conversationId: selectedConversationId.value, typing: false })
      }
    }, 1200)
  }
}

function handleTypingEvent(payload: TypingPayload) {
  if (payload.userId === profile.value?.id || payload.conversationId !== selectedConversationId.value) {
    return
  }
  if (!payload.typing) {
    typingIndicator.value = ''
    if (typingIndicatorTimer.value !== null) {
      window.clearTimeout(typingIndicatorTimer.value)
      typingIndicatorTimer.value = null
    }
    return
  }
  typingIndicator.value = `${payload.nickname} 正在输入...`
  if (typingIndicatorTimer.value !== null) {
    window.clearTimeout(typingIndicatorTimer.value)
  }
  typingIndicatorTimer.value = window.setTimeout(() => {
    typingIndicator.value = ''
    typingIndicatorTimer.value = null
  }, 1500)
}

function cleanupTypingTimers() {
  if (typingIndicatorTimer.value !== null) {
    window.clearTimeout(typingIndicatorTimer.value)
    typingIndicatorTimer.value = null
  }
  if (typingStopTimer.value !== null) {
    window.clearTimeout(typingStopTimer.value)
    typingStopTimer.value = null
  }
}
</script>

<template>
  <AppShell
    :profile="profile"
    :request-count="friendRequests.filter((item) => item.status === 'PENDING').length + incomingGroupJoinRequests.filter((item) => item.status === 'PENDING').length"
    :moment-notice-count="momentNoticeCount"
    :interaction-unread-count="interactionUnreadCount"
    @refresh="bootstrap"
    @logout="logout"
    @change-status="changePresenceStatus"
  >
    <div class="workspace chat-workspace">
      <section class="workspace-sidebar">
        <div class="workspace-card stretch" v-loading="loadingSidebar">
          <div class="workspace-card-header workspace-card-header-sidebar">
            <div class="workspace-title-block">
              <p class="workspace-kicker">消息</p>
              <h2 class="workspace-title-nowrap">最近对话</h2>
            </div>
            <div class="workspace-header-actions workspace-header-actions-stacked">
              <el-button class="sidebar-action-button" type="primary" plain :icon="Plus" @click="addFriendVisible = true">添加好友</el-button>
              <el-button class="sidebar-action-button" type="primary" :icon="FolderAdd" @click="groupDialogVisible = true">新建群聊</el-button>
            </div>
          </div>

          <div class="conversation-list">
            <button
              v-for="conversation in conversations"
              :key="conversation.id"
              class="conversation-row"
              :class="{ active: conversation.id === selectedConversationId, pinned: conversation.pinned }"
              @click="openConversation(conversation.id)"
            >
              <div class="conversation-avatar" :class="{ pinned: conversation.pinned }">
                <img v-if="conversation.avatarUrl" :src="resolveAssetUrl(conversation.avatarUrl)" alt="conversation avatar" class="avatar-image" />
                <template v-else>{{ conversation.title.slice(0, 1) }}</template>
              </div>
              <div class="conversation-copy">
                <div class="conversation-topline">
                  <strong>
                    {{ conversation.title }}
                    <i v-if="conversation.pinned" class="pin-chip">置顶</i>
                    <i v-if="isConversationMuted(conversation.id)" class="mute-chip">已静音</i>
                  </strong>
                  <span>{{ formatConversationTime(conversation.lastMessageTime) }}</span>
                </div>
                <p :class="{ 'conversation-draft-preview': Boolean(conversationDrafts[conversation.id]?.content?.trim()) }">
                  {{ conversationPreviewText(conversation) }}
                </p>
              </div>
              <span v-if="hasUnread(conversation)" class="conversation-unread-dot" />
            </button>
          </div>
        </div>
      </section>

      <main
        class="chat-panel"
        :class="{ dragging: isDragOver }"
        @dragenter.prevent="handleDragEnter"
        @dragover="handleDragOver"
        @dragleave="handleDragLeave"
        @drop="handleDrop"
      >
        <header class="chat-header">
          <div class="chat-header-top">
            <div class="chat-header-title">
              <p class="eyebrow">实时连接 {{ socketReady ? '已连接' : '离线' }}</p>
              <h1>{{ selectedConversation?.title || '请选择一个会话' }}</h1>
              <p class="muted" v-if="selectedConversation?.type === 'GROUP' && selectedGroupId">
                群组 #{{ selectedGroupId }} | {{ groupMembers.length }} 位成员
              </p>
            </div>
            <el-button
              class="chat-header-toggle"
              text
              type="primary"
              :icon="headerActionsCollapsed ? ArrowDown : ArrowUp"
              @click="toggleHeaderActionsCollapsed"
            >
              {{ headerActionsCollapsed ? '展开工具栏' : '收起工具栏' }}
            </el-button>
          </div>
          <div class="chat-header-toolbar" :class="{ collapsed: headerActionsCollapsed }">
            <div class="chat-header-actions">
              <el-input v-model="historyKeyword" placeholder="搜索当前会话" :prefix-icon="Search" />
              <el-date-picker
                v-model="historyRange"
                type="datetimerange"
                start-placeholder="开始时间"
                end-placeholder="结束时间"
              />
              <el-button @click="applyHistoryFilters">应用</el-button>
              <el-button :disabled="!historyFilterActive" @click="resetHistoryFilters">重置</el-button>
              <el-button :disabled="!selectedConversationId || !canLoadMoreHistory" @click="loadMoreHistory">加载更多</el-button>
              <el-button v-if="selectedConversationId" @click="togglePinConversation">
                {{ selectedConversation?.pinned ? '取消置顶' : '置顶会话' }}
              </el-button>
              <el-button v-if="selectedConversationId" plain @click="toggleConversationMute">
                {{ selectedConversationMuted ? '恢复提醒' : '静音会话' }}
              </el-button>
              <el-select
                v-if="selectedConversationId"
                :model-value="selectedConversationTone"
                class="conversation-tone-select"
                placeholder="消息提示音"
                @change="updateConversationTone($event as ConversationAlertTone)"
              >
                <el-option
                  v-for="option in toneOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
              <span v-if="selectedConversationUsesSpecialCareTone && selectedConversationTone === 'ganlu'" class="special-tone-hint">特别关心默认提示音：甘露</span>
              <div v-if="selectedConversation?.type === 'PRIVATE' && callState === 'idle'" class="call-launcher-actions">
                <el-button :disabled="!canStartVoiceCall" @click="startVoiceCall">
                  发起语音通话
                </el-button>
                <el-button :disabled="!canStartVideoCall" @click="startVideoCall">
                  发起视频语音通话
                </el-button>
              </div>
              <el-button
                v-if="selectedConversation?.type === 'PRIVATE' && currentCallConversationId === selectedConversationId && callState !== 'idle'"
                type="danger"
                plain
                @click="callState === 'incoming' ? rejectIncomingCall() : endCurrentCall()"
              >
                {{ callState === 'incoming' ? '拒绝通话' : '挂断通话' }}
              </el-button>
              <el-dropdown @command="handleHistoryExportCommand">
                <el-button :loading="importingHistory" :disabled="!selectedConversationId">
                  导出聊天记录
                  <el-icon class="el-icon--right"><ArrowDown /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="txt">TXT</el-dropdown-item>
                    <el-dropdown-item command="json">JSON</el-dropdown-item>
                    <el-dropdown-item command="html">HTML</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button type="danger" plain :icon="Delete" :disabled="!selectedConversationId" @click="clearCurrentConversation">
                清理聊天记录
              </el-button>
            </div>
          </div>
        </header>

        <div v-if="mentionBannerText" class="mention-banner">
          <el-alert :title="mentionBannerText" type="warning" show-icon :closable="false" />
        </div>

        <div v-if="muteBannerText" class="mention-banner">
          <el-alert :title="muteBannerText" type="error" show-icon :closable="false" />
        </div>

        <div v-if="isCurrentGroupDisbanded" class="mention-banner">
          <el-alert title="该群聊已解散，当前只支持查看历史消息和资料。" type="warning" show-icon :closable="false" />
        </div>

        <div v-if="typingIndicator" class="mention-banner">
          <el-alert :title="typingIndicator" type="info" show-icon :closable="false" />
        </div>

        <section v-if="multiSelectMode" class="batch-toolbar">
          <div class="batch-toolbar-copy">
            <strong>已选 {{ selectedMessageIds.length }} 条消息</strong>
            <span>右键消息即可快速进入多选，支持合并转发、逐条转发、收藏和删除。</span>
          </div>
          <div class="batch-toolbar-actions">
            <el-button plain @click="toggleSelectAllMessages">
              {{ allSelectableMessagesSelected ? '取消全选' : '全选消息' }}
            </el-button>
            <el-button plain :disabled="!selectedBatchMessages.length" @click="openBatchForwardDialog('merge')">合并转发</el-button>
            <el-button plain :disabled="!selectedBatchMessages.length" @click="openBatchForwardDialog('sequential')">逐条转发</el-button>
            <el-button plain :disabled="!selectedBatchMessages.length" @click="favoriteSelectedMessages">收藏</el-button>
            <el-button type="danger" plain :disabled="!selectedBatchMessages.length" @click="deleteSelectedMessages">删除</el-button>
            <el-button @click="exitMultiSelectMode">取消多选</el-button>
          </div>
        </section>

        <div v-if="callState !== 'idle' && currentCallConversationId === selectedConversationId" class="mention-banner">
          <el-alert :title="callBannerTitle" type="success" show-icon :closable="false">
            <template #default>
              <span v-if="callState === 'connected'" class="call-duration">通话时长 {{ callDurationText }}</span>
              <el-button
                v-if="callState === 'incoming'"
                size="small"
                type="primary"
                @click="acceptIncomingCall"
              >
                接听
              </el-button>
              <el-button
                v-if="callState === 'incoming'"
                size="small"
                @click="rejectIncomingCall()"
              >
                拒绝
              </el-button>
              <el-button
                v-if="callState !== 'incoming'"
                size="small"
                type="danger"
                plain
                @click="endCurrentCall()"
              >
                挂断
              </el-button>
            </template>
          </el-alert>
        </div>

        <section
          v-if="currentCallType === 'video' && callState !== 'idle' && currentCallConversationId === selectedConversationId"
          class="call-video-panel"
        >
          <div class="call-video-stage">
            <video
              v-show="hasRemoteVideoTrack"
              ref="remoteVideoRef"
              autoplay
              playsinline
              class="call-video-remote"
            />
            <div v-if="!hasRemoteVideoTrack" class="call-video-placeholder">
              <strong>{{ callPeerName }}</strong>
              <span>{{ callState === 'connected' ? '对方暂未开启摄像头。' : '正在等待对方视频画面...' }}</span>
            </div>
            <video
              v-show="hasLocalVideoTrack"
              ref="localVideoRef"
              autoplay
              muted
              playsinline
              class="call-video-local"
            />
            <div v-if="!hasLocalVideoTrack" class="call-video-local call-video-local-placeholder">
              摄像头未开启
            </div>
          </div>
        </section>

        <section v-if="selectedConversation?.type === 'GROUP'" class="chat-group-bar">
          <div class="chat-group-bar-header">
            <div class="chat-group-bar-copy">
              <p class="workspace-kicker">群组栏</p>
              <strong>群成员、投票、签到、公告和精华入口</strong>
              <span>收起后给聊天对话窗口让出更多空间。</span>
            </div>
            <el-button
              class="chat-header-toggle chat-group-bar-toggle"
              text
              type="primary"
              :icon="chatGroupBarCollapsed ? ArrowDown : ArrowUp"
              @click="toggleChatGroupBarCollapsed"
            >
              {{ chatGroupBarCollapsed ? '展开群组栏' : '收起群组栏' }}
            </el-button>
          </div>

          <div class="chat-group-bar-toolbar" :class="{ collapsed: chatGroupBarCollapsed }">
            <section class="group-action-hub">
              <button class="group-action-tile group-action-tile-compact" type="button" @click="openGroupMembersDialog">
                <UserFilled class="group-action-tile-icon" />
                <div class="group-action-tile-copy">
                  <strong>群成员</strong>
                  <span>{{ groupMembers.length }} 位成员，可查看和修改群昵称</span>
                </div>
              </button>
              <button class="group-action-tile group-action-tile-compact" type="button" @click="openGroupPollDialog">
                <CollectionTag class="group-action-tile-icon" />
                <div class="group-action-tile-copy">
                  <strong>群投票</strong>
                  <span>{{ currentGroupPolls.length ? `${currentGroupPolls.length} 个投票进行中` : '发起第一个群投票' }}</span>
                </div>
              </button>
              <button class="group-action-tile group-action-tile-compact" type="button" :disabled="!canCheckInCurrentGroup" @click="checkInCurrentGroup">
                <Calendar class="group-action-tile-icon" />
                <div class="group-action-tile-copy">
                  <strong>{{ currentGroupCheckIn?.checkedInToday ? '今日已签到' : '群签到' }}</strong>
                  <span>{{ currentGroupCheckIn ? `${currentGroupCheckIn.todayCount} 人已签到` : '进入群聊后即可签到' }}</span>
                </div>
              </button>
              <button class="group-action-tile group-action-tile-compact" type="button" @click="openGroupNoticeDialog">
                <ChatDotRound class="group-action-tile-icon" />
                <div class="group-action-tile-copy">
                  <strong>群公告</strong>
                  <span>{{ currentGroup?.notice ? '查看或编辑当前群公告' : '当前还没有群公告' }}</span>
                </div>
              </button>
              <button class="group-action-tile group-action-tile-compact" type="button" @click="openGroupEssenceDialog">
                <CollectionTag class="group-action-tile-icon" />
                <div class="group-action-tile-copy">
                  <strong>群精华</strong>
                  <span>{{ currentGroupEssences.length ? `已收录 ${currentGroupEssences.length} 条重点消息` : '把重要消息收录成群精华' }}</span>
                </div>
              </button>
              <article class="group-action-tile group-action-tile-compact group-summary-tile">
                <Search class="group-action-tile-icon" />
                <div class="group-action-tile-copy group-summary-tile-copy">
                  <strong>聊天记录总结</strong>
                  <span>生成后的内容会保存在本群历史中，查看卡片不会因为鼠标移动而消失。</span>
                    <div class="group-summary-tile-actions">
                    <el-button size="small" type="primary" :loading="generatingGroupChatSummary" :disabled="isCurrentGroupDisbanded" @click="generateGroupChatSummary">
                      一键总结聊天记录
                    </el-button>
                    <el-button size="small" plain @click="openGroupSummaryDialog">
                      总结聊天记录查看
                    </el-button>
                  </div>
                </div>
              </article>
            </section>

            <section class="group-panel-strip">
              <button
                class="group-panel-chip"
                :class="{ active: activeGroupInfoPanel === 'notice' }"
                data-panel="notice"
                type="button"
                :aria-expanded="activeGroupInfoPanel === 'notice'"
                @click="toggleGroupInfoPanel('notice')"
              >
                <ChatDotRound class="group-panel-chip-icon" />
                <div class="group-panel-chip-copy">
                  <strong>群公告</strong>
                  <span>{{ currentGroup?.notice ? '查看或编辑当前群公告' : '暂无群公告，点击查看' }}</span>
                </div>
              </button>
              <button
                class="group-panel-chip"
                :class="{ active: activeGroupInfoPanel === 'checkin' }"
                data-panel="checkin"
                type="button"
                :aria-expanded="activeGroupInfoPanel === 'checkin'"
                @click="toggleGroupInfoPanel('checkin')"
              >
                <Calendar class="group-panel-chip-icon" />
                <div class="group-panel-chip-copy">
                  <strong>今日签到</strong>
                  <span>{{ currentGroupCheckIn ? `${currentGroupCheckIn.todayCount} 人已签到` : '点击查看今日签到' }}</span>
                </div>
              </button>
              <button
                class="group-panel-chip"
                :class="{ active: activeGroupInfoPanel === 'polls' }"
                data-panel="polls"
                type="button"
                :aria-expanded="activeGroupInfoPanel === 'polls'"
                @click="toggleGroupInfoPanel('polls')"
              >
                <CollectionTag class="group-panel-chip-icon" />
                <div class="group-panel-chip-copy">
                  <strong>群投票</strong>
                  <span>{{ currentGroupPolls.length ? `${currentGroupPolls.length} 个投票` : '点击查看投票入口' }}</span>
                </div>
              </button>
              <button
                class="group-panel-chip"
                :class="{ active: activeGroupInfoPanel === 'essence' }"
                data-panel="essence"
                type="button"
                :aria-expanded="activeGroupInfoPanel === 'essence'"
                @click="toggleGroupInfoPanel('essence')"
              >
                <CollectionTag class="group-panel-chip-icon" />
                <div class="group-panel-chip-copy">
                  <strong>群精华</strong>
                  <span>{{ currentGroupEssences.length ? `${currentGroupEssences.length} 条已收录` : '点击查看群精华' }}</span>
                </div>
              </button>
            </section>

            <section
              v-if="activeGroupInfoPanel"
              id="group-panel-stage"
              class="notice-card group-panel-stage"
              :data-panel="activeGroupInfoPanel"
            >
              <template v-if="activeGroupInfoPanel === 'notice'">
                <header>
                  <strong>群公告</strong>
                  <el-button size="small" text @click="openGroupNoticeDialog">{{ canManageActiveGroup ? '编辑' : '查看' }}</el-button>
                </header>
                <p>{{ currentGroup?.notice || '暂无群公告。' }}</p>
              </template>

              <template v-else-if="activeGroupInfoPanel === 'checkin'">
                <header>
                  <strong>今日签到</strong>
                  <span class="muted">{{ currentGroupCheckIn?.todayCount ?? 0 }} 人已签到</span>
                </header>
                <p>
                  {{
                    currentGroupCheckIn
                      ? (currentGroupCheckIn.checkedInToday ? `你已连续签到 ${currentGroupCheckIn.streakDays} 天。` : '今天还没有签到，点击上方按钮打个卡吧。')
                      : '签到信息会在群签到数据加载后显示在这里。'
                  }}
                </p>
                <div v-if="currentGroupCheckIn?.todayMembers.length" class="checkin-list">
                  <div v-for="member in currentGroupCheckIn.todayMembers.slice(0, 8)" :key="`${member.userId}-${member.checkInTime}`" class="checkin-item">
                    <div class="checkin-avatar">
                      <img v-if="member.avatarUrl" :src="resolveAssetUrl(member.avatarUrl)" alt="check-in avatar" class="avatar-image" />
                      <template v-else>{{ (member.groupNickname || member.nickname).slice(0, 1) }}</template>
                    </div>
                    <div class="checkin-copy">
                      <strong>{{ member.groupNickname || member.nickname }}</strong>
                      <span>{{ formatConversationTime(member.checkInTime) }} · 连签 {{ member.streakDays }} 天</span>
                    </div>
                  </div>
                </div>
              </template>

              <template v-else-if="activeGroupInfoPanel === 'polls'">
                <header>
                  <strong>群投票</strong>
                  <span class="muted">{{ currentGroupPolls.length }} 个投票</span>
                </header>
                <div v-if="currentGroupPolls.length" class="poll-list">
                  <article v-for="poll in currentGroupPolls" :key="poll.id" class="poll-card">
                    <header>
                      <strong>{{ poll.question }}</strong>
                      <span>{{ poll.creatorNickname }} · {{ formatConversationTime(poll.createdAt) }}</span>
                    </header>
                    <p class="muted">共 {{ poll.totalVotes }} 票 · {{ poll.multipleChoice ? '多选投票' : '单选投票' }}</p>
                    <div class="poll-options">
                      <button
                        v-for="option in poll.options"
                        :key="option.id"
                        class="poll-option"
                        :class="{ selected: poll.myOptionIds.includes(option.id) }"
                        :disabled="poll.closed || isCurrentGroupDisbanded"
                        @click="poll.multipleChoice ? voteMultipleOptions(poll) : voteSingleOption(poll, option.id)"
                      >
                        <strong>{{ option.optionText }}</strong>
                        <span>{{ option.voteCount }} 票</span>
                      </button>
                    </div>
                  </article>
                </div>
                <p v-else class="muted">还没有群投票，点击上方按钮发起一个吧。</p>
              </template>

              <template v-else-if="activeGroupInfoPanel === 'essence'">
                <header>
                  <strong>群精华</strong>
                  <div class="essence-card-header-actions">
                    <span class="muted">{{ currentGroupEssences.length }} 条精华</span>
                    <el-button size="small" text @click="openGroupEssenceDialog">查看全部</el-button>
                  </div>
                </header>
                <div v-if="currentGroupEssences.length" class="essence-list">
                  <article v-for="essence in currentGroupEssences.slice(0, 3)" :key="essence.messageId" class="essence-card">
                    <header>
                      <strong>{{ essence.sender.nickname }}</strong>
                      <span>{{ formatConversationTime(essence.sendTime) }}</span>
                    </header>
                    <p>{{ buildEssencePreview(essence) }}</p>
                    <footer class="essence-card-footer">
                      <span class="muted">收录者 {{ essence.essenceSetBy.nickname }} · {{ formatConversationTime(essence.essenceSetAt) }}</span>
                      <el-button v-if="canManageActiveGroup" size="small" text type="warning" @click="clearGroupEssence(essence.messageId)">取消精华</el-button>
                    </footer>
                  </article>
                </div>
                <p v-else class="muted">还没有群精华，管理员可在消息操作区收录重点消息。</p>
              </template>
            </section>
          </div>
        </section>

        <section ref="messageStreamRef" class="message-stream" v-loading="loadingHistory" @scroll.passive="handleMessageStreamScroll">
          <div v-if="!messages.length" class="empty-state">当前筛选条件下暂无消息。</div>
          <template v-for="(message, index) in messages" :key="message.id">
            <div
              v-if="shouldRenderUnreadDivider(index)"
              :ref="setUnreadDividerRef"
              class="unread-divider"
              :class="{ fading: shouldFadeUnreadDivider(index) }"
            >
              <span>以下是未读消息</span>
            </div>
            <div
              v-if="isSystemMessage(message)"
              class="message-row system"
            >
              <article class="message-bubble system-record" :class="{ 'wallet-system-card': isWalletSystemMessage(message) }">
                <header>
                  <strong>
                    {{
                      isCallRecordMessage(message)
                        ? '通话记录'
                        : isWalletTransferMessage(message)
                          ? '转账记录'
                          : isWalletRedPacketMessage(message)
                            ? '红包记录'
                            : '系统消息'
                    }}
                  </strong>
                  <span v-if="!isWalletSystemMessage(message)">{{ formatMessageTime(message.sendTime) }}</span>
                  <i v-else class="wallet-status-chip" :class="walletStatusTone(message)">{{ walletStatusLabel(message) }}</i>
                </header>
                <template v-if="isWalletSystemMessage(message)">
                  <div class="wallet-system-body">
                    <strong class="wallet-system-amount">{{ walletAmountLabel(message) }}</strong>
                    <p class="wallet-system-summary">{{ formatSystemMessageContent(message) }}</p>
                    <div class="wallet-system-meta-list">
                      <span v-if="walletProgressLabel(message)">{{ walletProgressLabel(message) }}</span>
                      <span v-if="walletExpiryLabel(message)">{{ walletExpiryLabel(message) }}</span>
                      <span v-if="walletMessageHint(message)">{{ walletMessageHint(message) }}</span>
                    </div>
                    <div class="wallet-system-actions">
                      <el-button v-if="canClaimWalletMessage(message)" size="small" type="danger" @click="claimWalletMessage(message)">
                        {{ walletActionLabel(message) }}
                      </el-button>
                      <el-button v-if="canOpenWalletDetail(message)" size="small" plain @click="openRedPacketDetail(message)">
                        查看详情
                      </el-button>
                      <span class="wallet-system-time">{{ formatMessageTime(message.sendTime) }}</span>
                    </div>
                  </div>
                </template>
                <p v-else>{{ formatSystemMessageContent(message) }}</p>
              </article>
            </div>
            <div
              v-else
              class="message-row"
              :class="{
                self: message.sender.id === profile?.id,
                selected: isMessageSelected(message.id),
                focused: focusedMessageId === message.id,
              }"
              :data-message-id="message.id"
              @contextmenu="handleMessageContextMenu(message, $event)"
            >
              <label v-if="multiSelectMode && isMessageSelectable(message)" class="message-select-toggle">
                <input
                  type="checkbox"
                  :checked="isMessageSelected(message.id)"
                  @change="toggleSelectedMessage(message.id)"
                />
                <span>选择</span>
              </label>
              <UserHoverCard
                v-if="message.sender.id !== profile?.id"
                :user="resolveHoverCardUser(message.sender.id, message.sender)"
                primary-action-label="查看资料"
                :secondary-action-label="canViewMomentsForUser(message.sender.id) ? '查看朋友圈' : undefined"
                @primary-action="openUserProfile(message.sender.id, message.sender)"
                @secondary-action="openUserMoments(message.sender.id)"
              >
                <div class="message-avatar">
                  <img v-if="message.sender.avatarUrl" :src="resolveAssetUrl(message.sender.avatarUrl)" alt="sender avatar" class="avatar-image" />
                  <template v-else>{{ message.sender.nickname.slice(0, 1) }}</template>
                </div>
              </UserHoverCard>
              <article class="message-bubble" :class="{ recalled: message.recalled }">
                <header>
                  <strong>
                    {{ message.sender.nickname }}
                    <i v-if="message.essenceMeta" class="essence-chip">精华</i>
                  </strong>
                  <span>{{ formatMessageTime(message.sendTime) }}</span>
                </header>

                <div v-if="message.replyTo" class="message-meta">
                  回复 {{ formatReplyPreview(message) }}
                </div>

                <img v-if="renderMessageContent(message) === 'image'" :src="resolveAssetUrl(message.content)" class="image-message" alt="image" />
                <audio v-else-if="renderMessageContent(message) === 'audio'" :src="resolveAssetUrl(message.content)" controls class="audio-message" />
                <a
                  v-else-if="renderMessageContent(message) === 'file'"
                  :href="resolveAssetUrl(message.content)"
                  target="_blank"
                  rel="noreferrer"
                  class="file-message"
                >
                  下载附件
                </a>
                <p v-else>{{ message.content }}</p>

                <div v-if="formatDeliveryStatus(message)" class="message-meta">
                  {{ formatDeliveryStatus(message) }}
                </div>

                <footer v-if="!multiSelectMode">
                  <el-button size="small" text @click.stop="toggleMessageFavorite(message)">
                    {{ isMessageFavorited(message) ? '取消收藏' : '收藏' }}
                  </el-button>
                  <el-button
                    v-if="canToggleMessageEssence(message) && !message.essenceMeta"
                    size="small"
                    text
                    type="warning"
                    @click.stop="markGroupEssence(message)"
                  >
                    设为精华
                  </el-button>
                  <el-button
                    v-if="canToggleMessageEssence(message) && message.essenceMeta"
                    size="small"
                    text
                    type="warning"
                    @click.stop="clearGroupEssence(message.id)"
                  >
                    取消精华
                  </el-button>
                  <el-button
                    v-if="canAddMessageToStickerPack(message)"
                    size="small"
                    text
                    @click.stop="addMessageToStickerPack(message)"
                  >
                    {{ hasMessageSticker(message) ? '已在表情包' : '加入表情包' }}
                  </el-button>
                  <el-button size="small" text @click.stop="setReplyTarget(message)">回复</el-button>
                  <el-button size="small" text @click.stop="openForwardDialog(message)">转发</el-button>
                  <el-button v-if="message.sender.id === profile?.id && !message.recalled" size="small" text type="danger" @click.stop="recallMessage(message)">
                    撤回
                  </el-button>
                  <el-button size="small" text @click.stop="deleteMessage(message)">
                    删除
                  </el-button>
                </footer>
              </article>
              <div v-if="message.sender.id === profile?.id" class="message-avatar self-avatar">
                <img v-if="message.sender.avatarUrl" :src="resolveAssetUrl(message.sender.avatarUrl)" alt="sender avatar" class="avatar-image" />
                <template v-else>{{ message.sender.nickname.slice(0, 1) }}</template>
              </div>
            </div>
          </template>
        </section>

        <section class="composer" v-if="selectedConversation">
          <div v-if="replyTarget" class="mention-banner">
            <el-alert
              :title="`正在回复 ${replyTarget.sender.nickname}：${buildMessagePreview(replyTarget)}`"
              type="info"
              show-icon
              :closable="false"
            >
              <template #default>
                <el-button size="small" text @click="clearReplyTarget">取消回复</el-button>
              </template>
            </el-alert>
          </div>
          <div v-if="currentDraftEntry" class="composer-draft-hint">
            当前会话草稿已自动保存，按会话单独保留。
            <span v-if="currentDraftEntry.updatedAt">
              最近保存于 {{ formatServerTime(currentDraftEntry.updatedAt, 'MM-DD HH:mm:ss') }}
            </span>
            <span>切换会话或刷新后会恢复。</span>
          </div>
          <div class="mention-row" v-if="selectedConversation.type === 'GROUP'">
            <el-select v-model="selectedMentions" multiple filterable placeholder="选择要 @ 的群成员">
              <el-option
                v-for="member in mentionOptions"
                :key="member.userId"
                :label="member.nickname"
                :value="member.userId"
              />
            </el-select>
          </div>
          <div class="composer-row">
            <div class="composer-input-stack">
              <div v-if="walletSnapshot" class="composer-wallet-pill">
                钱包余额 {{ formatMoney(walletSnapshot.balanceAmount) }} 元
              </div>
            <el-input
              v-model="composer"
              type="textarea"
              :rows="3"
              :disabled="isMutedInCurrentGroup || isCurrentGroupDisbanded"
              placeholder="输入消息，消息内容会自动保存为草稿。"
              @input="handleComposerInput"
              @keydown="handleComposerKeydown"
            />
            </div>
            <div class="composer-actions">
              <el-popover
                :visible="stickerPopoverVisible"
                trigger="manual"
                placement="top-end"
                :width="360"
                :show-after="80"
                :hide-after="220"
                :enterable="true"
                popper-class="sticker-hover-card-popper"
              >
                <template #reference>
                  <button
                    class="emoji-trigger-button"
                    type="button"
                    @mouseenter="openStickerPopover"
                    @mouseleave="scheduleStickerPopoverClose"
                    @focus="openStickerPopover"
                    @blur="scheduleStickerPopoverClose"
                  >
                    <CollectionTag class="icon" />
                    <span>表情包</span>
                  </button>
                </template>

                <div
                  class="sticker-hover-card"
                  @mouseenter="openStickerPopover"
                  @mouseleave="scheduleStickerPopoverClose"
                >
                  <section class="sticker-hover-card-section">
                    <div class="sticker-hover-card-header">
                      <span class="favorite-emoji-label">文字表情</span>
                      <span class="muted">点击即可插入输入框。</span>
                    </div>
                    <div class="emoji-row emoji-row-popover">
                      <div v-for="emoji in emojiChoices" :key="`composer-${emoji}`" class="emoji-entry">
                        <button class="emoji-chip" @click="appendEmoji(emoji)">{{ emoji }}</button>
                      </div>
                    </div>
                  </section>

                  <section class="sticker-hover-card-section">
                    <div class="sticker-hover-card-header">
                      <span class="favorite-emoji-label">表情包</span>
                      <span class="muted">群聊里发过的图片可以加入到这里，点击即可发送。</span>
                    </div>
                    <div v-if="stickerPack.length" class="sticker-grid sticker-grid-popover">
                      <button
                        v-for="item in stickerPack"
                        :key="`composer-sticker-${item.id}`"
                        class="sticker-entry"
                        type="button"
                        :disabled="isMutedInCurrentGroup"
                        @click="sendSticker(item)"
                      >
                        <img :src="resolveAssetUrl(item.imageUrl)" alt="sticker" class="sticker-image" />
                        <span>{{ item.sourceConversationTitle }}</span>
                        <i class="sticker-remove" @click.stop="removeSticker(item)">移除</i>
                      </button>
                    </div>
                    <p v-else class="muted sticker-hover-empty">表情包还是空的，先把群聊里的图片加入进来吧。</p>
                  </section>
                </div>
              </el-popover>
              <label class="upload-trigger">
                <Upload class="icon" />
                <span>上传文件</span>
                <input type="file" hidden :disabled="isMutedInCurrentGroup || isCurrentGroupDisbanded" @change="uploadFiles" />
              </label>
              <button class="icon-button" :class="{ live: recording }" :disabled="isMutedInCurrentGroup || isCurrentGroupDisbanded" @click="toggleRecording">
                <Microphone class="icon" />
                <span>语音</span>
              </button>
              <button
                class="wallet-action-button wallet-action-button-red"
                type="button"
                :disabled="isMutedInCurrentGroup || isCurrentGroupDisbanded"
                @click="openRedPacketDialog"
              >
                红包
              </button>
              <button
                v-if="selectedConversation.type === 'PRIVATE'"
                class="wallet-action-button"
                type="button"
                :disabled="isMutedInCurrentGroup || isCurrentGroupDisbanded"
                @click="openTransferDialog"
              >
                转账
              </button>
              <button class="icon-button send" :disabled="isMutedInCurrentGroup || isCurrentGroupDisbanded" @click="sendTextMessage">
                <Promotion class="icon" />
                <span>发送</span>
              </button>
            </div>
          </div>
        </section>
      </main>
    </div>

    <el-dialog v-model="addFriendVisible" title="发送好友申请" width="420">
      <el-form label-position="top">
        <el-form-item label="目标用户名">
          <el-input v-model="addFriendForm.targetUsername" />
        </el-form-item>
        <el-form-item label="验证消息">
          <el-input v-model="addFriendForm.verifyMessage" type="textarea" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addFriendVisible = false">取消</el-button>
        <el-button type="primary" @click="submitFriendRequest">发送</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="groupDialogVisible" title="创建群聊" width="520">
      <el-form label-position="top">
        <el-form-item label="群名称">
          <el-input v-model="createGroupForm.groupName" />
        </el-form-item>
        <el-form-item label="群头像">
          <div class="profile-avatar-field">
            <img v-if="createGroupForm.groupAvatar" :src="resolveAssetUrl(createGroupForm.groupAvatar)" alt="group avatar preview" class="profile-avatar-preview" />
            <div class="avatar-upload-copy">
              <p v-if="!createGroupForm.groupAvatar" class="muted">上传图片设置群头像。</p>
              <p class="muted">建议使用方形图片，方便群聊列表和群资料展示。</p>
            </div>
            <label class="upload-trigger">
              <Upload class="icon" />
              <input type="file" accept="image/*" hidden @change="uploadGroupAvatar($event, 'create')" />
            </label>
          </div>
        </el-form-item>
        <el-form-item label="群公告">
          <el-input v-model="createGroupForm.notice" type="textarea" />
        </el-form-item>
        <el-form-item label="邀请好友">
          <el-select v-model="createGroupForm.memberIds" multiple filterable>
            <el-option v-for="friend in friends" :key="friend.userId" :label="friend.nickname" :value="friend.userId" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="createGroup">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="groupMembersDialogVisible" title="群成员" width="640">
      <div class="member-dialog-shell">
        <div v-if="canManageGroup" class="member-toolbar member-toolbar-card">
          <div class="member-toolbar-main">
            <el-select
              v-model="inviteMemberId"
              filterable
              placeholder="邀请好友加入本群"
              class="member-invite-select"
              :disabled="!canManageActiveGroup"
            >
              <el-option v-for="friend in availableInviteFriends" :key="friend.userId" :label="friend.nickname" :value="friend.userId" />
            </el-select>
            <el-button
              type="primary"
              :disabled="!inviteMemberId || !canManageActiveGroup"
              @click="inviteMemberToCurrentGroup"
            >
              邀请成员
            </el-button>
          </div>
          <div class="member-toolbar-side">
            <div class="member-avatar-upload">
              <span class="muted">上传群头像</span>
              <label class="upload-trigger">
                <Upload class="icon" />
                <input type="file" accept="image/*" hidden :disabled="groupAvatarUploadBusy || !canManageActiveGroup" @change="uploadGroupAvatar($event, 'current')" />
              </label>
            </div>
          </div>
        </div>
        <div v-else-if="canLeaveCurrentGroup" class="member-toolbar member-toolbar-card member-toolbar-simple">
          <p class="muted">当前可以查看群成员信息。</p>
        </div>
        <div class="member-toolbar member-toolbar-footer" v-if="canLeaveCurrentGroup">
          <el-button type="danger" plain @click="leaveCurrentGroup">退出群聊</el-button>
        </div>
      </div>
      <el-alert
        v-if="isCurrentGroupDisbanded"
        title="群聊已解散，当前成员面板仅支持查看资料和历史申请。"
        type="warning"
        show-icon
        :closable="false"
      />
      <div v-if="canManageGroup && currentGroupJoinRequests.length" class="request-list">
        <article v-for="request in currentGroupJoinRequests" :key="`group-join-${request.id}`" class="request-row">
          <div class="contact-avatar">
            <img v-if="request.applicantAvatarUrl" :src="resolveAssetUrl(request.applicantAvatarUrl)" alt="join applicant avatar" class="avatar-image" />
            <template v-else>{{ request.applicantNickname.slice(0, 1) }}</template>
          </div>
          <div class="contact-copy">
            <strong>{{ request.applicantNickname }}</strong>
            <p>@{{ request.applicantUsername }} · {{ formatJoinRequestStatus(request.status) }}</p>
            <span>{{ request.verifyMessage }}</span>
          </div>
          <div class="contact-actions">
            <el-button size="small" type="primary" :disabled="!canManageActiveGroup" @click="approveGroupJoinRequest(request.id)">通过</el-button>
            <el-button size="small" :disabled="!canManageActiveGroup" @click="rejectGroupJoinRequest(request.id)">拒绝</el-button>
          </div>
        </article>
      </div>
      <div class="member-list">
        <div v-for="member in groupMembers" :key="member.userId" class="member-row">
          <div>
            <strong>{{ member.groupNickname || member.nickname }}</strong>
            <p class="muted">@{{ member.username }} | {{ formatGroupRole(member.role) }}</p>
            <p v-if="member.groupNickname" class="muted">默认昵称：{{ member.nickname }}</p>
            <p class="muted" v-if="member.muteEndTime">禁言至 {{ formatConversationTime(member.muteEndTime) }}</p>
          </div>
          <div class="action-row">
            <el-button
              v-if="canEditGroupNicknameForMember(member)"
              size="small"
              @click="editGroupNickname(member)"
            >
              群昵称
            </el-button>
            <el-button
              v-if="canModerateGroupMember(member)"
              size="small"
              type="warning"
              plain
              @click="muteMember(member)"
            >
              禁言
            </el-button>
            <el-button
              v-if="canModerateGroupMember(member)"
              size="small"
              type="danger"
              plain
              @click="kickMember(member.userId)"
            >
              移出
            </el-button>
            <el-button
              v-if="canOwnGroup && member.role === 'MEMBER' && member.userId !== profile?.id"
              size="small"
              plain
              :disabled="!canOwnActiveGroup"
              @click="updateMemberRole(member, 'ADMIN')"
            >
              设管理员
            </el-button>
            <el-button
              v-if="canOwnGroup && member.role === 'ADMIN' && member.userId !== profile?.id"
              size="small"
              plain
              :disabled="!canOwnActiveGroup"
              @click="updateMemberRole(member, 'MEMBER')"
            >
              取消管理员
            </el-button>
            <el-button
              v-if="canOwnGroup && member.userId !== profile?.id"
              size="small"
              type="danger"
              plain
              :disabled="!canOwnActiveGroup"
              @click="transferGroupOwner(member)"
            >
              转让群主
            </el-button>
          </div>
        </div>
      </div>
      <div v-if="canOwnGroup" class="member-toolbar member-toolbar-footer">
        <el-button type="danger" plain :disabled="!canOwnActiveGroup" @click="disbandCurrentGroup">解散群聊</el-button>
      </div>
    </el-dialog>

    <el-dialog v-model="groupNoticeDialogVisible" title="群公告" width="520">
      <el-form label-position="top">
        <el-form-item label="公告内容">
          <el-input v-model="groupNoticeForm.notice" type="textarea" :rows="6" :disabled="!canManageActiveGroup" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupNoticeDialogVisible = false">关闭</el-button>
        <el-button v-if="canManageActiveGroup" type="primary" :loading="savingGroupNotice" @click="saveGroupNotice">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="groupPollDialogVisible" title="发起群投票" width="560">
      <el-form label-position="top">
        <el-form-item label="投票主题">
          <el-input v-model="createPollForm.question" maxlength="120" show-word-limit />
        </el-form-item>
        <el-form-item label="投票方式">
          <el-switch v-model="createPollForm.multipleChoice" inline-prompt active-text="多选" inactive-text="单选" />
        </el-form-item>
        <el-form-item label="投票选项">
          <div class="poll-form-options">
            <div v-for="(_option, index) in createPollForm.options" :key="`poll-option-${index}`" class="poll-form-row">
              <el-input v-model="createPollForm.options[index]" :placeholder="`选项 ${index + 1}`" maxlength="120" />
              <el-button plain :disabled="createPollForm.options.length <= 2" @click="removePollOptionField(index)">删除</el-button>
            </div>
            <el-button plain @click="addPollOptionField">新增选项</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeGroupPollDialog">取消</el-button>
        <el-button type="primary" :disabled="isCurrentGroupDisbanded" @click="submitGroupPoll">发布投票</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="groupPollVoteDialogVisible" title="多选投票" width="520">
      <div v-if="activeMultipleChoicePoll" class="poll-vote-dialog">
        <header class="poll-vote-dialog-header">
          <strong>{{ activeMultipleChoicePoll.question }}</strong>
          <span class="muted">可多选，再次提交会覆盖你之前的选择。</span>
        </header>
        <el-checkbox-group v-model="selectedPollOptionIds" class="poll-vote-options">
          <el-checkbox
            v-for="option in activeMultipleChoicePoll.options"
            :key="option.id"
            :value="option.id"
            class="poll-vote-option"
          >
            <span>{{ option.optionText }}</span>
            <i class="muted">{{ option.voteCount }} 票</i>
          </el-checkbox>
        </el-checkbox-group>
      </div>
      <template #footer>
        <el-button @click="closeGroupPollVoteDialog">取消</el-button>
        <el-button type="primary" :disabled="isCurrentGroupDisbanded" @click="submitMultipleChoiceVote">提交投票</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="groupEssenceDialogVisible" title="群精华消息" width="620">
      <div class="essence-dialog" v-loading="loadingGroupEssences">
        <article v-for="essence in currentGroupEssences" :key="essence.messageId" class="essence-card">
          <header>
            <strong>{{ essence.sender.nickname }}</strong>
            <span>{{ formatConversationTime(essence.sendTime) }}</span>
          </header>
          <p>{{ buildEssencePreview(essence) }}</p>
          <footer class="essence-card-footer">
            <span class="muted">收录者 {{ essence.essenceSetBy.nickname }} · {{ formatConversationTime(essence.essenceSetAt) }}</span>
            <el-button v-if="canManageActiveGroup" size="small" text type="warning" @click="clearGroupEssence(essence.messageId)">取消精华</el-button>
          </footer>
        </article>
        <p v-if="!currentGroupEssences.length" class="muted">当前还没有群精华。</p>
      </div>
      <template #footer>
        <el-button @click="groupEssenceDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="groupSummaryDialogVisible"
      title="总结聊天记录查看"
      width="920"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <section class="summary-dialog">
        <header class="summary-dialog-toolbar">
          <div class="summary-dialog-copy">
            <strong>群聊总结历史卡片</strong>
            <p class="muted">总结会稳定保存在这里，右侧内容区支持滚动条、鼠标滚轮和左键拖拽浏览。</p>
          </div>
          <div class="summary-dialog-toolbar-actions">
            <el-button :loading="loadingGroupChatSummaries" @click="refreshGroupChatSummaryHistory">刷新记录</el-button>
            <el-button type="primary" plain :loading="generatingGroupChatSummary" @click="generateGroupChatSummary">生成最新总结</el-button>
          </div>
        </header>

        <div class="summary-dialog-panels">
          <section class="summary-history" v-loading="loadingGroupChatSummaries">
            <header>
              <strong>历史总结</strong>
              <span class="muted">{{ groupChatSummaries.length }} 条记录</span>
            </header>
            <p v-if="groupChatSummaryListError" class="muted summary-empty">{{ groupChatSummaryListError }}</p>
            <div v-else-if="groupChatSummaries.length" class="summary-history-list">
              <button
                v-for="summary in groupChatSummaries"
                :key="summary.id"
                class="summary-history-item"
                :class="{ active: selectedGroupChatSummaryId === summary.id }"
                type="button"
                @click="selectGroupChatSummary(summary.id)"
              >
                <strong>{{ formatGroupChatSummaryTitle(summary) }}</strong>
                <span>{{ summary.scopeLabel }} · {{ summary.messageCount }} 条消息</span>
                <span>{{ summary.createdByNickname }} · {{ formatConversationTime(summary.createdAt) }}</span>
              </button>
            </div>
            <p v-else class="muted summary-empty">当前还没有聊天总结，点击右上角按钮生成第一条吧。</p>
          </section>

          <section class="summary-detail" v-loading="loadingGroupChatSummaryDetail">
            <template v-if="activeGroupChatSummary">
              <header class="summary-detail-header">
                <strong>{{ formatGroupChatSummaryTitle(activeGroupChatSummary) }}</strong>
                <span class="muted">{{ activeGroupChatSummary.createdByNickname }}</span>
              </header>
              <div class="summary-detail-meta">
                <span>{{ activeGroupChatSummary.scopeLabel }} · {{ activeGroupChatSummary.messageCount }} 条消息</span>
                <span>
                  {{ formatConversationTime(activeGroupChatSummary.rangeStart) }}
                  至
                  {{ formatConversationTime(activeGroupChatSummary.rangeEnd) }}
                </span>
                <span>内容较长时可直接滚动，或按住鼠标左键拖拽浏览。</span>
              </div>
              <article
                ref="groupSummaryDetailContentRef"
                class="summary-detail-content"
                :class="{ dragging: groupSummaryDetailDrag.active }"
                @mousedown="startGroupSummaryDetailDrag"
              >
                {{ activeGroupChatSummary.content }}
              </article>
            </template>
            <p v-else-if="groupChatSummaryDetailError" class="muted summary-empty">{{ groupChatSummaryDetailError }}</p>
            <p v-else class="muted summary-empty">从左侧选择一条历史总结，或先生成最新总结。</p>
          </section>
        </div>
      </section>
      <template #footer>
        <el-button @click="closeGroupSummaryDialog">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="profileDialogVisible" title="编辑个人资料" width="480">
      <el-form label-position="top">
        <el-form-item label="昵称">
          <el-input v-model="profileForm.nickname" />
        </el-form-item>
        <el-form-item label="头像">
          <div class="profile-avatar-field">
            <img v-if="profileForm.avatarUrl" :src="resolveAssetUrl(profileForm.avatarUrl)" alt="avatar preview" class="profile-avatar-preview" />
            <p v-else class="muted">上传图片更新头像。</p>
            <label class="upload-trigger">
              <Upload class="icon" />
              <input type="file" accept="image/*" hidden @change="handleProfileAvatarUpload" />
            </label>
          </div>
        </el-form-item>
        <el-form-item label="个性签名">
          <el-input v-model="profileForm.signature" type="textarea" maxlength="255" show-word-limit />
          <p class="muted profile-form-hint">
            支持 emoji 和换行，最多 255 字，当前还可输入 {{ signatureRemaining }} 字。
          </p>
        </el-form-item>
        <el-form-item label="在线状态">
          <el-select v-model="profileForm.status" placeholder="请选择状态">
            <el-option
              v-for="option in statusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeProfileDialog">取消</el-button>
        <el-button type="primary" @click="saveProfile">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="userProfileDialogVisible" title="资料查看" width="460">
      <div v-if="activeUserProfile" class="friend-profile-card">
        <div class="friend-profile-header">
          <div class="friend-profile-avatar">
            <img v-if="activeUserProfile.avatarUrl" :src="resolveAssetUrl(activeUserProfile.avatarUrl)" alt="user profile avatar" class="avatar-image" />
            <template v-else>{{ activeUserProfile.nickname.slice(0, 1) }}</template>
          </div>
          <div class="friend-profile-copy">
            <strong>{{ activeUserProfile.nickname }}</strong>
            <p>@{{ activeUserProfile.username }}</p>
            <span
              v-if="activeUserProfile.statusLabel"
              class="presence-pill"
              :class="activeUserProfile.statusTone ? `presence-pill-${activeUserProfile.statusTone}` : ''"
            >
              <i class="presence-dot" />
              {{ activeUserProfile.statusLabel }}
            </span>
          </div>
        </div>

        <div class="friend-profile-grid">
          <div class="friend-profile-item">
            <span>个性签名</span>
            <strong>{{ activeUserProfile.signature || '这个人还没有填写签名。' }}</strong>
          </div>
          <div class="friend-profile-item">
            <span>共同群数</span>
            <strong>{{ activeUserProfile.isFriend ? `${activeUserProfile.commonGroupCount ?? 0} 个` : '仅好友资料可见' }}</strong>
          </div>
          <div class="friend-profile-item">
            <span>群身份</span>
            <strong>{{ activeUserProfile.groupRoleLabel || '普通用户' }}</strong>
          </div>
          <div class="friend-profile-item">
            <span>朋友圈</span>
            <strong v-if="canViewMomentsForUser(activeUserProfile.userId)">
              <button class="friend-profile-link-button" type="button" @click="openUserMoments(activeUserProfile.userId)">只看 TA 本人发布的朋友圈</button>
            </strong>
            <strong v-else>仅好友可见</strong>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="closeUserProfile">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="forwardDialogVisible" :title="forwardDialogTitle" width="480">
      <el-form label-position="top">
        <el-form-item label="目标会话">
          <el-select v-model="forwardTargetConversationId" placeholder="请选择会话">
            <el-option
              v-for="conversation in conversations"
              :key="conversation.id"
              :label="conversation.title"
              :value="conversation.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="消息预览">
          <el-input :model-value="batchForwardPreview" type="textarea" :rows="forwardDialogMode === 'single' ? 4 : 8" disabled />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeForwardDialog">取消</el-button>
        <el-button type="primary" :disabled="!forwardTargetConversationId" @click="confirmForwardMessage">转发</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="transferDialogVisible" title="发起转账" width="420">
      <el-form label-position="top">
        <el-form-item label="金额（元）">
          <el-input v-model="transferForm.amountText" placeholder="例如 88.88" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="transferForm.remark" maxlength="255" show-word-limit placeholder="选填，告诉对方这笔钱是做什么的" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitTransfer">发送转账</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="redPacketDialogVisible" title="发送红包" width="460">
      <el-form label-position="top">
        <el-form-item label="总金额（元）">
          <el-input v-model="redPacketForm.amountText" placeholder="例如 18.88" />
        </el-form-item>
        <template v-if="selectedConversation?.type === 'GROUP'">
          <el-form-item label="红包个数">
            <el-input-number v-model="redPacketForm.totalCount" :min="1" :max="100" />
          </el-form-item>
          <el-form-item label="分配方式">
            <el-radio-group v-model="redPacketForm.distributionType">
              <el-radio value="FIXED">平均金额</el-radio>
              <el-radio value="RANDOM">随机金额</el-radio>
            </el-radio-group>
          </el-form-item>
        </template>
        <p class="muted">
          {{ selectedConversation?.type === 'GROUP' ? '群红包 5 分钟内未领完会自动退回，金额最高的是手气王。' : '私聊红包需要对方领取后才算成功，5 分钟未领取自动退回。' }}
        </p>
      </el-form>
      <template #footer>
        <el-button @click="redPacketDialogVisible = false">取消</el-button>
        <el-button type="danger" @click="submitRedPacket">发送红包</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="redPacketDetailDialogVisible" title="红包详情" width="520">
      <div v-if="activeRedPacketDetail" class="wallet-detail-dialog">
        <div class="wallet-detail-hero">
          <strong>{{ formatMoney(activeRedPacketDetail.totalAmount) }} 元</strong>
          <span>{{ activeRedPacketDetail.distributionType === 'RANDOM' ? '拼手气红包' : '普通红包' }}</span>
          <em>{{ activeRedPacketDetail.status === 'REFUNDED' ? '已退回' : activeRedPacketDetail.status === 'CLAIMED' ? '已领完' : '领取中' }}</em>
        </div>
        <div class="wallet-detail-grid">
          <div>
            <span>领取进度</span>
            <strong>{{ activeRedPacketDetail.claimedCount }}/{{ activeRedPacketDetail.totalCount }}</strong>
          </div>
          <div>
            <span>剩余金额</span>
            <strong>{{ formatMoney(activeRedPacketDetail.remainingAmount) }} 元</strong>
          </div>
          <div>
            <span>截止时间</span>
            <strong>{{ formatServerTime(activeRedPacketDetail.expiresAt, 'MM-DD HH:mm:ss') }}</strong>
          </div>
          <div>
            <span>手气王</span>
            <strong>{{ activeRedPacketDetail.status === 'CLAIMED' && activeRedPacketDetail.kingNickname ? activeRedPacketDetail.kingNickname : '暂未产生' }}</strong>
          </div>
        </div>
        <div class="wallet-claim-list">
          <article v-for="claim in activeRedPacketDetail.claims" :key="`${claim.userId}-${claim.claimedAt}`" class="wallet-claim-row">
            <div>
              <strong>{{ claim.nickname }}</strong>
              <span>{{ formatServerTime(claim.claimedAt, 'MM-DD HH:mm:ss') }}</span>
            </div>
            <div class="wallet-claim-amount">
              <strong>{{ formatMoney(claim.amount) }} 元</strong>
              <i v-if="claim.king">手气王</i>
            </div>
          </article>
          <p v-if="!activeRedPacketDetail.claims.length" class="muted">暂时还没有人领取这个红包。</p>
        </div>
      </div>
      <template #footer>
        <el-button @click="redPacketDetailDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
    <audio ref="remoteAudioRef" autoplay playsinline hidden />
  </AppShell>
</template>
