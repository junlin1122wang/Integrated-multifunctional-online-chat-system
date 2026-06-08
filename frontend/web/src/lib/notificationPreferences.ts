import type { ConversationAlertTone } from '../types'

type SpecialCareFriendLike = {
  userId: number
  specialCare?: boolean | null
}

const VALID_TONES: ConversationAlertTone[] = ['classic', 'soft', 'chime', 'ganlu']
let sharedToneAudioContext: AudioContext | null = null

function userKey(userId?: number | null) {
  return userId || 'guest'
}

function mutedConversationStorageKey(userId?: number | null) {
  return `im-muted-conversations:${userKey(userId)}`
}

function conversationToneStorageKey(userId?: number | null) {
  return `im-conversation-tones:${userKey(userId)}`
}

function specialCareStorageKey(userId?: number | null) {
  return `im-special-care-friends:${userKey(userId)}`
}

function specialCareToneDefaultStorageKey(userId?: number | null) {
  return `im-special-care-tone-defaults:${userKey(userId)}`
}

function ensureToneAudioContext() {
  if (typeof window === 'undefined') {
    return null
  }
  const AudioContextConstructor = window.AudioContext || (window as typeof window & {
    webkitAudioContext?: typeof AudioContext
  }).webkitAudioContext
  if (!AudioContextConstructor) {
    return null
  }
  sharedToneAudioContext ??= new AudioContextConstructor()
  return sharedToneAudioContext
}

export function loadMutedConversationIds(userId?: number | null) {
  const raw = window.localStorage.getItem(mutedConversationStorageKey(userId))
  if (!raw) {
    return []
  }
  try {
    const parsed = JSON.parse(raw) as number[]
    return Array.isArray(parsed)
      ? parsed.filter((item): item is number => typeof item === 'number')
      : []
  } catch {
    return []
  }
}

export function persistMutedConversationIds(userId: number | null | undefined, ids: number[]) {
  window.localStorage.setItem(mutedConversationStorageKey(userId), JSON.stringify(ids))
}

export function loadConversationTonePreferences(userId?: number | null) {
  const raw = window.localStorage.getItem(conversationToneStorageKey(userId))
  if (!raw) {
    return {} as Record<number, ConversationAlertTone>
  }
  try {
    const parsed = JSON.parse(raw) as Record<string, ConversationAlertTone>
    return Object.fromEntries(
      Object.entries(parsed)
        .filter((entry): entry is [string, ConversationAlertTone] => VALID_TONES.includes(entry[1]))
        .map(([conversationId, tone]) => [Number(conversationId), tone]),
    ) as Record<number, ConversationAlertTone>
  } catch {
    return {}
  }
}

export function persistConversationTonePreferences(
  userId: number | null | undefined,
  preferences: Record<number, ConversationAlertTone>,
) {
  window.localStorage.setItem(conversationToneStorageKey(userId), JSON.stringify(preferences))
}

export function loadSpecialCareUserIds(userId?: number | null) {
  const raw = window.localStorage.getItem(specialCareStorageKey(userId))
  if (!raw) {
    return []
  }
  try {
    const parsed = JSON.parse(raw) as number[]
    return Array.isArray(parsed)
      ? parsed.filter((item): item is number => typeof item === 'number')
      : []
  } catch {
    return []
  }
}

export function persistSpecialCareUserIds(userId: number | null | undefined, ids: number[]) {
  window.localStorage.setItem(specialCareStorageKey(userId), JSON.stringify(ids))
}

export function loadSpecialCareToneDefaultConversationIds(userId?: number | null) {
  const raw = window.localStorage.getItem(specialCareToneDefaultStorageKey(userId))
  if (!raw) {
    return []
  }
  try {
    const parsed = JSON.parse(raw) as number[]
    return Array.isArray(parsed)
      ? parsed.filter((item): item is number => typeof item === 'number')
      : []
  } catch {
    return []
  }
}

export function persistSpecialCareToneDefaultConversationIds(
  userId: number | null | undefined,
  ids: number[],
) {
  window.localStorage.setItem(specialCareToneDefaultStorageKey(userId), JSON.stringify(ids))
}

export function markSpecialCareToneDefaultConversation(userId: number | null | undefined, conversationId: number) {
  const nextIds = new Set(loadSpecialCareToneDefaultConversationIds(userId))
  nextIds.add(conversationId)
  persistSpecialCareToneDefaultConversationIds(userId, [...nextIds])
}

export function unmarkSpecialCareToneDefaultConversation(
  userId: number | null | undefined,
  conversationId: number,
) {
  persistSpecialCareToneDefaultConversationIds(
    userId,
    loadSpecialCareToneDefaultConversationIds(userId).filter((id) => id !== conversationId),
  )
}

export function syncSpecialCareUserIds(userId: number | null | undefined, friends: SpecialCareFriendLike[]) {
  const ids = friends
    .filter((friend) => Boolean(friend.specialCare))
    .map((friend) => friend.userId)
  persistSpecialCareUserIds(userId, ids)
  return ids
}

export function resolveConversationAlertTone(
  userId: number | null | undefined,
  conversationId: number,
  peerUserId?: number | null,
) {
  const tonePreferences = loadConversationTonePreferences(userId)
  if (tonePreferences[conversationId]) {
    return tonePreferences[conversationId]
  }
  const specialCareIds = new Set(loadSpecialCareUserIds(userId))
  if (peerUserId && specialCareIds.has(peerUserId)) {
    return 'ganlu' satisfies ConversationAlertTone
  }
  return 'classic'
}

export async function playNotificationTone(tone: ConversationAlertTone) {
  const context = ensureToneAudioContext()
  if (!context) {
    return
  }
  if (context.state === 'suspended') {
    await context.resume().catch(() => {})
  }
  const now = context.currentTime
  const preset: Record<ConversationAlertTone, { frequencies: number[], duration: number, wave: OscillatorType, gain: number }> = {
    classic: { frequencies: [740, 988], duration: 0.14, wave: 'sine', gain: 0.04 },
    soft: { frequencies: [440, 554, 659], duration: 0.19, wave: 'triangle', gain: 0.026 },
    chime: { frequencies: [1046, 1568, 1318], duration: 0.1, wave: 'square', gain: 0.024 },
    ganlu: { frequencies: [622, 784, 932, 1046], duration: 0.15, wave: 'triangle', gain: 0.028 },
  }
  const current = preset[tone]
  current.frequencies.forEach((frequency, index) => {
    const oscillator = context.createOscillator()
    const gainNode = context.createGain()
    const startAt = now + index * current.duration * 0.82
    oscillator.type = current.wave
    oscillator.frequency.setValueAtTime(frequency, startAt)
    oscillator.frequency.exponentialRampToValueAtTime(frequency * (tone === 'ganlu' ? 1.04 : 1.08), startAt + current.duration * 0.8)
    gainNode.gain.setValueAtTime(0.0001, startAt)
    gainNode.gain.exponentialRampToValueAtTime(current.gain, startAt + 0.012)
    gainNode.gain.exponentialRampToValueAtTime(0.0001, startAt + current.duration)
    oscillator.connect(gainNode)
    gainNode.connect(context.destination)
    oscillator.start(startAt)
    oscillator.stop(startAt + current.duration)
  })
}
