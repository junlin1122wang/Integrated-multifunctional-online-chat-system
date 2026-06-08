import type { CallInvitePayload } from '../types'

type PendingCallInvite = CallInvitePayload & {
  storedAt: string
}

const PENDING_CALL_INVITE_KEY = 'im-pending-call-invite'
const PENDING_CALL_INVITE_TTL_MS = 3 * 60 * 1000

function isExpired(storedAt?: string) {
  if (!storedAt) {
    return true
  }
  const timestamp = Date.parse(storedAt)
  if (Number.isNaN(timestamp)) {
    return true
  }
  return Date.now() - timestamp > PENDING_CALL_INVITE_TTL_MS
}

export function savePendingCallInvite(payload: CallInvitePayload) {
  const nextPayload: PendingCallInvite = {
    ...payload,
    storedAt: new Date().toISOString(),
  }
  window.sessionStorage.setItem(PENDING_CALL_INVITE_KEY, JSON.stringify(nextPayload))
}

export function readPendingCallInvite() {
  try {
    const raw = window.sessionStorage.getItem(PENDING_CALL_INVITE_KEY)
    if (!raw) {
      return null
    }
    const parsed = JSON.parse(raw) as Partial<PendingCallInvite>
    if (
      typeof parsed.sessionId !== 'string'
      || !parsed.sessionId.trim()
      || typeof parsed.conversationId !== 'number'
      || typeof parsed.fromUserId !== 'number'
      || typeof parsed.fromUsername !== 'string'
      || typeof parsed.fromNickname !== 'string'
      || (parsed.callType !== 'voice' && parsed.callType !== 'video')
      || isExpired(parsed.storedAt)
    ) {
      clearPendingCallInvite()
      return null
    }
    return {
      sessionId: parsed.sessionId,
      conversationId: parsed.conversationId,
      fromUserId: parsed.fromUserId,
      fromUsername: parsed.fromUsername,
      fromNickname: parsed.fromNickname,
      callType: parsed.callType,
    } satisfies CallInvitePayload
  } catch {
    clearPendingCallInvite()
    return null
  }
}

export function clearPendingCallInvite() {
  window.sessionStorage.removeItem(PENDING_CALL_INVITE_KEY)
}
