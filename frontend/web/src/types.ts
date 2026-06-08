export type ApiEnvelope<T> = {
  success: boolean
  message: string
  data: T
}

export type ContentType = 'TEXT' | 'EMOJI' | 'IMAGE' | 'AUDIO' | 'FILE' | 'SYSTEM' | 'RECALL'
export type MessageDeliveryStatus = 'SENT' | 'DELIVERED' | 'READ'
export type ConversationAlertTone = 'classic' | 'soft' | 'chime' | 'ganlu'
export type MomentAudienceMode = 'ALL_FRIENDS' | 'INCLUDE_ONLY' | 'EXCLUDE_LIST'
export type MomentVisibilityWindow = 'ALL' | 'THREE_DAYS' | 'ONE_MONTH' | 'SIX_MONTHS' | 'PRIVATE'

export type AuthUser = {
  id: number
  username: string
  nickname: string
  email?: string | null
  phone?: string | null
  avatarUrl?: string | null
  signature?: string | null
  qzoneUrl?: string | null
  loginCount: number
  status: string
  role: string
  momentVisibilityWindow: MomentVisibilityWindow
}

export type UserPresenceStatus = 'ONLINE' | 'BUSY' | 'AWAY' | 'INVISIBLE' | 'Q_ME' | 'DO_NOT_DISTURB' | 'OFFLINE' | 'DISABLED'

export type AuthPayload = {
  token: string
  user: AuthUser
}

export type Conversation = {
  id: number
  type: 'PRIVATE' | 'GROUP'
  title: string
  avatarUrl?: string | null
  lastMessagePreview?: string | null
  lastMessageType?: ContentType | null
  unreadCount: number
  lastMessageTime?: string | null
  groupId?: number | null
  notice?: string | null
  groupStatus?: 'ACTIVE' | 'DISBANDED' | null
  groupDisbandedAt?: string | null
  pinned: boolean
  privatePeerUserId?: number | null
  privatePeerUsername?: string | null
  privatePeerNickname?: string | null
}

export type GroupSummary = {
  id: number
  conversationId: number
  groupName: string
  groupAvatar?: string | null
  notice?: string | null
  ownerId: number
  status: 'ACTIVE' | 'DISBANDED'
  disbandedAt?: string | null
}

export type GroupCheckInRow = {
  userId: number
  username: string
  nickname: string
  groupNickname?: string | null
  avatarUrl?: string | null
  checkInTime: string
  streakDays: number
}

export type GroupCheckInSummary = {
  groupId: number
  checkInDate: string
  checkedInToday: boolean
  streakDays: number
  todayCount: number
  todayMembers: GroupCheckInRow[]
}

export type GroupPollOption = {
  id: number
  optionText: string
  voteCount: number
}

export type GroupPoll = {
  id: number
  question: string
  multipleChoice: boolean
  closed: boolean
  createdAt: string
  creatorNickname: string
  totalVotes: number
  votedByCurrentUser: boolean
  myOptionIds: number[]
  options: GroupPollOption[]
}

export type MessageSystemMeta = {
  kind: string
  callType?: 'voice' | 'video' | string | null
  result?: string | null
  durationSeconds?: number | null
  summaryText?: string | null
  orderId?: number | null
  orderStatus?: string | null
  amount?: number | null
  totalAmount?: number | null
  totalCount?: number | null
  claimedCount?: number | null
  distributionType?: string | null
  expiresAt?: string | null
  claimHint?: string | null
  kingUserId?: number | null
  kingNickname?: string | null
}

export type MessageEssenceMeta = {
  setByUserId: number
  setByNickname: string
  setAt: string
}

export type Message = {
  id: number
  conversationId: number
  contentType: ContentType
  content: string
  recalled: boolean
  sender: {
    id: number
    username: string
    nickname: string
    avatarUrl?: string | null
  }
  sendTime: string
  atUserIds: number[]
  replyTo?: {
    messageId: number
    senderNickname: string
    contentPreview: string
  } | null
  systemMeta?: MessageSystemMeta | null
  essenceMeta?: MessageEssenceMeta | null
  deliveryStatus?: MessageDeliveryStatus | null
  deliveredAt?: string | null
  readAt?: string | null
}

export type MessageSearchResult = {
  messageId: number
  conversationId: number
  conversationTitle: string
  conversationAvatarUrl?: string | null
  contentType: ContentType
  contentPreview: string
  sender: {
    id: number
    username: string
    nickname: string
    avatarUrl?: string | null
  }
  sendTime: string
}

export type FriendRequest = {
  id: number
  fromUsername: string
  fromNickname: string
  verifyMessage: string
  status: string
}

export type SentFriendRequest = {
  id: number
  targetUserId: number
  targetUsername: string
  targetNickname: string
  targetAvatarUrl?: string | null
  verifyMessage: string
  status: 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'IGNORED'
  createdAt: string
}

export type UserSearchResult = {
  id: number
  username: string
  nickname: string
  avatarUrl?: string | null
  signature?: string | null
  commonGroupCount: number
  relationStatus: 'NONE' | 'FRIEND' | 'OUTGOING_PENDING' | 'INCOMING_PENDING'
}

export type FriendGroup = {
  id: number
  groupName: string
  sortOrder: number
}

export type Friend = {
  friendshipId: number
  userId: number
  username: string
  nickname: string
  avatarUrl?: string | null
  signature?: string | null
  status: string
  remark?: string | null
  blocked: boolean
  specialCare: boolean
  groupId?: number | null
  groupName?: string | null
  commonGroupCount?: number | null
  qzoneUrl?: string | null
}

export type GroupMember = {
  userId: number
  username: string
  nickname: string
  groupNickname?: string | null
  avatarUrl?: string | null
  role: string
  muteEndTime?: string | null
}

export type GroupSearchResult = {
  id: number
  conversationId: number
  groupName: string
  groupAvatar?: string | null
  notice?: string | null
  ownerId: number
  ownerNickname: string
  memberCount: number
  relationStatus: 'NONE' | 'JOINED' | 'PENDING'
}

export type GroupJoinRequest = {
  id: number
  groupId: number
  groupName: string
  applicantUserId: number
  applicantUsername: string
  applicantNickname: string
  applicantAvatarUrl?: string | null
  verifyMessage: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED'
  createdAt: string
  reviewedAt?: string | null
  reviewedByUserId?: number | null
  reviewedByNickname?: string | null
}

export type OutgoingGroupJoinRequest = {
  id: number
  groupId: number
  conversationId: number
  groupName: string
  groupAvatar?: string | null
  ownerNickname: string
  verifyMessage: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED'
  createdAt: string
  reviewedAt?: string | null
  reviewedByUserId?: number | null
  reviewedByNickname?: string | null
}

export type FileUpload = {
  id: number
  originalName: string
  accessUrl: string
  mimeType?: string | null
  contentType: ContentType
  size: number
  durationSeconds?: number | null
}

export type WsEvent<T = unknown> = {
  type: string
  conversationId: number
  payload: T
}

export type MessageDeliveryPayload = {
  messageId: number
  conversationId: number
  message: Message
  deliveredAt?: string | null
}

export type MessageReadPayload = {
  conversationId: number
  readerUserId: number
  readerUsername: string
  messageIds: number[]
  readAt: string
}

export type MessageRecalledPayload = {
  messageId: number
  conversationId: number
  recalled: boolean
}

export type MessageEnvelope = {
  id: number
  conversationId: number
  contentType: ContentType | string
  content: string
  recalled: boolean
  sender: {
    id: number
    username: string
    nickname: string
    avatarUrl?: string | null
  }
  sendTime: string
  atUserIds: number[]
  replyTo?: {
    messageId: number
    senderNickname: string
    contentPreview: string
  } | null
  systemMeta?: MessageSystemMeta | null
  essenceMeta?: MessageEssenceMeta | null
  deliveryStatus?: MessageDeliveryStatus | string | null
  deliveredAt?: string | null
  readAt?: string | null
}

export type TypingPayload = {
  conversationId: number
  userId: number
  username: string
  nickname: string
  typing: boolean
}

export type PresenceChangedPayload = {
  userId: number
  username: string
  status: UserPresenceStatus
}

export type CallType = 'voice' | 'video'

export type CallInvitePayload = {
  sessionId: string
  conversationId: number
  fromUserId: number
  fromUsername: string
  fromNickname: string
  callType: CallType
}

export type CallResponsePayload = {
  sessionId: string
  conversationId: number
  fromUserId: number
  fromUsername: string
  fromNickname: string
  accepted: boolean
  reason: string
}

export type CallSignalPayload = {
  sessionId: string
  conversationId: number
  fromUserId: number
  fromUsername: string
  fromNickname: string
  signalType: 'offer' | 'answer' | 'candidate'
  sdp?: string | null
  candidate?: string | null
  sdpMid?: string | null
  sdpMLineIndex?: number | null
}

export type CallEndedPayload = {
  sessionId: string
  conversationId: number
  fromUserId: number
  fromUsername: string
  fromNickname: string
  reason: string
}

export type GroupEssenceRow = {
  messageId: number
  conversationId: number
  contentType: ContentType | string
  content: string
  sender: {
    id: number
    username: string
    nickname: string
    avatarUrl?: string | null
  }
  sendTime: string
  essenceSetBy: {
    userId: number
    nickname: string
  }
  essenceSetAt: string
}

export type GroupChatSummaryListItem = {
  id: number
  groupId: number
  conversationId: number
  groupNameSnapshot: string
  scopeLabel: string
  messageCount: number
  rangeStart: string
  rangeEnd: string
  createdAt: string
  createdByNickname: string
}

export type GroupChatSummaryDetail = GroupChatSummaryListItem & {
  content: string
}

export type MomentAuthor = {
  id: number
  username: string
  nickname: string
  avatarUrl?: string | null
  signature?: string | null
}

export type MomentImage = {
  id: number
  imageUrl: string
  sortOrder: number
}

export type MomentComment = {
  id: number
  author: MomentAuthor
  content: string
  createdAt: string
  deletableByCurrentUser: boolean
}

export type MomentLikeUser = {
  userId: number
  nickname: string
}

export type MomentLikeSummary = {
  count: number
  likedByCurrentUser: boolean
  users: MomentLikeUser[]
}

export type MomentPost = {
  id: number
  author: MomentAuthor
  content: string
  images: MomentImage[]
  likeSummary: MomentLikeSummary
  comments: MomentComment[]
  ownedByCurrentUser: boolean
  pinned: boolean
  createdAt: string
}

export type MomentFeedItem = MomentPost

export type MomentDraft = {
  content: string
  imageUrls: string[]
  audienceMode: MomentAudienceMode
  audienceUserIds: number[]
  updatedAt: string
}

export type MomentInteraction = {
  interactionId: string
  type: 'LIKE' | 'COMMENT' | string
  postId: number
  postPreview: string
  actor: {
    userId: number
    username: string
    nickname: string
    avatarUrl?: string | null
  }
  commentContent?: string | null
  createdAt: string
  read: boolean
}

export type ConversationDraft = {
  conversationId: number
  content: string
  updatedAt: string
}

export type WalletLedger = {
  id: number
  type: string
  amount: number
  direction: 'IN' | 'OUT' | string
  status: string
  relatedOrderType?: string | null
  relatedOrderId?: number | null
  balanceAfter: number
  remark?: string | null
  createdAt: string
}

export type WalletProfile = {
  userId: number
  balanceAmount: number
  recentLedgers: WalletLedger[]
}

export type TransferOrder = {
  id: number
  conversationId: number
  amount: number
  status: string
  expiresAt?: string | null
  messageId?: number | null
  remark?: string | null
}

export type RedPacketClaimRow = {
  userId: number
  nickname: string
  amount: number
  claimedAt: string
  king: boolean
}

export type RedPacketOrder = {
  id: number
  conversationId: number
  scope: string
  distributionType: string
  totalAmount: number
  totalCount: number
  claimedCount: number
  remainingAmount: number
  status: string
  expiresAt?: string | null
  messageId?: number | null
}

export type RedPacketDetail = RedPacketOrder & {
  finishedAt?: string | null
  refundAt?: string | null
  kingUserId?: number | null
  kingNickname?: string | null
  claims: RedPacketClaimRow[]
}
