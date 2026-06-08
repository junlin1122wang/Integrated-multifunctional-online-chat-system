export type ApiEnvelope<T> = {
  success: boolean
  message: string
  data: T
}

export type AuthPayload = {
  token: string
  user: {
    id: number
    username: string
    nickname: string
    role: string
    status: string
    loginCount: number
  }
}

export type AdminUser = {
  id: number
  username: string
  nickname: string
  email?: string | null
  phone?: string | null
  status: string
  role: string
  loginCount: number
}

export type AdminActionResponse = {
  targetId: number
  status: string
}

export type AdminLog = {
  id: number
  action: string
  targetType: string
  targetId: string
  details: string
  adminUsername: string
  createdAt: string
}

export type AdminMessage = {
  id: number
  conversationId: number
  groupId?: number | null
  contentType: string
  content: string
  recalled: boolean
  senderUsername: string
  sendTime: string
}

export type AdminGroup = {
  id: number
  conversationId: number
  groupName: string
  groupAvatar?: string | null
  notice?: string | null
  ownerUsername: string
}
