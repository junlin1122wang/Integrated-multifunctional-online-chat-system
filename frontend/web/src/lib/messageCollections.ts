import type { ContentType } from '../types'

export type FavoriteMessageRecord = {
  key: string
  messageId: number
  conversationId: number
  conversationTitle: string
  contentType: ContentType
  content: string
  sender: {
    id: number
    username: string
    nickname: string
    avatarUrl?: string | null
  }
  sendTime: string
  favoritedAt: string
}

export type StickerPackItem = {
  id: string
  imageUrl: string
  sourceMessageId: number
  sourceConversationId: number
  sourceConversationTitle: string
  addedAt: string
}

type FavoriteMessageDraft = Omit<FavoriteMessageRecord, 'favoritedAt' | 'key'>
type StickerPackDraft = Omit<StickerPackItem, 'addedAt' | 'id'>

function readList<T>(key: string) {
  try {
    const raw = window.localStorage.getItem(key)
    if (!raw) {
      return [] as T[]
    }
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed as T[] : []
  } catch {
    return [] as T[]
  }
}

function writeList<T>(key: string, items: T[]) {
  window.localStorage.setItem(key, JSON.stringify(items))
}

function favoriteStorageKey(userId: number) {
  return `im-message-favorites:${userId}`
}

function stickerStorageKey(userId: number) {
  return `im-sticker-pack:${userId}`
}

export function buildFavoriteMessageKey(conversationId: number, messageId: number) {
  return `${conversationId}:${messageId}`
}

export function buildStickerPackItemId(imageUrl: string) {
  return imageUrl
}

export function listFavoriteMessages(userId: number) {
  return readList<FavoriteMessageRecord>(favoriteStorageKey(userId))
    .filter((item) => typeof item?.key === 'string' && typeof item?.content === 'string')
    .sort((left, right) => right.favoritedAt.localeCompare(left.favoritedAt))
}

export function isFavoriteMessage(userId: number, conversationId: number, messageId: number) {
  const key = buildFavoriteMessageKey(conversationId, messageId)
  return listFavoriteMessages(userId).some((item) => item.key === key)
}

export function toggleFavoriteMessage(userId: number, draft: FavoriteMessageDraft) {
  const items = listFavoriteMessages(userId)
  const key = buildFavoriteMessageKey(draft.conversationId, draft.messageId)
  const existing = items.find((item) => item.key === key)
  if (existing) {
    writeList(
      favoriteStorageKey(userId),
      items.filter((item) => item.key !== key),
    )
    return false
  }
  const nextItem: FavoriteMessageRecord = {
    ...draft,
    key,
    favoritedAt: new Date().toISOString(),
  }
  writeList(favoriteStorageKey(userId), [nextItem, ...items])
  return true
}

export function addFavoriteMessage(userId: number, draft: FavoriteMessageDraft) {
  const items = listFavoriteMessages(userId)
  const key = buildFavoriteMessageKey(draft.conversationId, draft.messageId)
  if (items.some((item) => item.key === key)) {
    return false
  }
  const nextItem: FavoriteMessageRecord = {
    ...draft,
    key,
    favoritedAt: new Date().toISOString(),
  }
  writeList(favoriteStorageKey(userId), [nextItem, ...items])
  return true
}

export function removeFavoriteMessage(userId: number, key: string) {
  const items = listFavoriteMessages(userId)
  writeList(
    favoriteStorageKey(userId),
    items.filter((item) => item.key !== key),
  )
}

export function listStickerPackItems(userId: number) {
  return readList<StickerPackItem>(stickerStorageKey(userId))
    .filter((item) => typeof item?.id === 'string' && typeof item?.imageUrl === 'string')
    .sort((left, right) => right.addedAt.localeCompare(left.addedAt))
}

export function hasStickerPackItem(userId: number, imageUrl: string) {
  const stickerId = buildStickerPackItemId(imageUrl)
  return listStickerPackItems(userId).some((item) => item.id === stickerId)
}

export function addStickerPackItem(userId: number, draft: StickerPackDraft) {
  const items = listStickerPackItems(userId)
  const id = buildStickerPackItemId(draft.imageUrl)
  if (items.some((item) => item.id === id)) {
    return false
  }
  const nextItem: StickerPackItem = {
    ...draft,
    id,
    addedAt: new Date().toISOString(),
  }
  writeList(stickerStorageKey(userId), [nextItem, ...items])
  return true
}

export function removeStickerPackItem(userId: number, id: string) {
  const items = listStickerPackItems(userId)
  writeList(
    stickerStorageKey(userId),
    items.filter((item) => item.id !== id),
  )
}
