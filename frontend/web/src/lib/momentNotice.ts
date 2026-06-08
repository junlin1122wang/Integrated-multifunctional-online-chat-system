import type { MomentPost } from '../types'

type SnapshotMap = Record<string, number>

function storageKey(userId: number) {
  return `im-moment-notice:${userId}`
}

export function summarizeMomentActivity(post: MomentPost, currentUserId: number) {
  const likeCount = post.likeSummary.users.filter((item) => item.userId !== currentUserId).length
  const commentCount = post.comments.filter((item) => item.author.id !== currentUserId).length
  return likeCount + commentCount
}

export function buildMomentSnapshot(posts: MomentPost[], currentUserId: number): SnapshotMap {
  return Object.fromEntries(
    posts.map((post) => [String(post.id), summarizeMomentActivity(post, currentUserId)]),
  )
}

export function readMomentSnapshot(userId: number): SnapshotMap {
  const raw = localStorage.getItem(storageKey(userId))
  if (!raw) {
    return {}
  }
  try {
    const parsed = JSON.parse(raw) as SnapshotMap
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

export function writeMomentSnapshot(userId: number, snapshot: SnapshotMap) {
  localStorage.setItem(storageKey(userId), JSON.stringify(snapshot))
}

export function mergeMomentSnapshot(userId: number, posts: MomentPost[], currentUserId: number) {
  const previous = readMomentSnapshot(userId)
  const next = { ...previous }
  for (const post of posts) {
    next[String(post.id)] = summarizeMomentActivity(post, currentUserId)
  }
  writeMomentSnapshot(userId, next)
  return next
}

export function countMomentNotice(posts: MomentPost[], currentUserId: number) {
  const snapshot = readMomentSnapshot(currentUserId)
  return posts.reduce((total, post) => {
    const current = summarizeMomentActivity(post, currentUserId)
    const previous = snapshot[String(post.id)] ?? 0
    return current > previous ? total + (current - previous) : total
  }, 0)
}
