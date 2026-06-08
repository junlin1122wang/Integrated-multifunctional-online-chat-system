type NotificationPayload = {
  title: string
  body: string
  icon?: string | null
  tag?: string
}

let baseTitle = ''
let initialized = false
let titleTimer: number | null = null
let unreadCount = 0
let latestLabel = ''
let visualAttentionEnabled = true
let baseFaviconHref = ''

function ensureInitialized() {
  if (initialized || typeof window === 'undefined' || typeof document === 'undefined') {
    return
  }
  initialized = true
  baseTitle = document.title
  const favicon = ensureFaviconLink()
  baseFaviconHref = favicon.href
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) {
      stopTitleTicker()
      restoreTitle()
      return
    }
    if (unreadCount > 0 && visualAttentionEnabled) {
      startTitleTicker()
    }
  })
}

function ensureFaviconLink() {
  let favicon = document.querySelector<HTMLLinkElement>('link[rel~="icon"]')
  if (!favicon) {
    favicon = document.createElement('link')
    favicon.rel = 'icon'
    favicon.href = '/favicon.svg'
    document.head.appendChild(favicon)
  }
  return favicon
}

function restoreTitle() {
  if (typeof document === 'undefined') {
    return
  }
  document.title = baseTitle || document.title
}

function stopTitleTicker() {
  if (titleTimer !== null) {
    window.clearInterval(titleTimer)
    titleTimer = null
  }
}

function startTitleTicker() {
  stopTitleTicker()
  if (typeof document === 'undefined') {
    return
  }
  const text = `【新消息】${latestLabel || `你有 ${unreadCount} 条未读消息`}    `
  let cursor = 0
  document.title = text
  titleTimer = window.setInterval(() => {
    document.title = `${text.slice(cursor)}${text.slice(0, cursor)}`
    cursor = (cursor + 1) % text.length
  }, 260)
}

function loadImage(src: string) {
  return new Promise<HTMLImageElement>((resolve, reject) => {
    const image = new Image()
    image.onload = () => resolve(image)
    image.onerror = reject
    image.src = src
  })
}

async function drawFaviconBadge(count: number) {
  ensureInitialized()
  const favicon = ensureFaviconLink()
  if (!baseFaviconHref) {
    baseFaviconHref = favicon.href
  }
  if (count <= 0) {
    favicon.href = baseFaviconHref
    return
  }
  try {
    const image = await loadImage(baseFaviconHref)
    const canvas = document.createElement('canvas')
    canvas.width = 64
    canvas.height = 64
    const context = canvas.getContext('2d')
    if (!context) {
      return
    }
    context.drawImage(image, 0, 0, 64, 64)
    context.fillStyle = '#ff4d4f'
    context.beginPath()
    context.arc(49, 15, 13, 0, Math.PI * 2)
    context.fill()
    context.fillStyle = '#ffffff'
    context.font = 'bold 20px sans-serif'
    context.textAlign = 'center'
    context.textBaseline = 'middle'
    context.fillText(count > 99 ? '99+' : String(count), 49, 15)
    favicon.href = canvas.toDataURL('image/png')
  } catch {
    favicon.href = baseFaviconHref
  }
}

export function requestDesktopNotificationPermission() {
  ensureInitialized()
  if (typeof window === 'undefined' || !('Notification' in window)) {
    return
  }
  if (Notification.permission !== 'default') {
    return
  }
  const askedKey = 'im-notification-permission-asked'
  if (window.localStorage.getItem(askedKey) === '1') {
    return
  }
  window.localStorage.setItem(askedKey, '1')
  void Notification.requestPermission().catch(() => {})
}

export function updateUnreadAttention(count: number, label?: string | null, enableVisualAttention = true) {
  ensureInitialized()
  unreadCount = count
  latestLabel = label?.trim() || latestLabel
  visualAttentionEnabled = enableVisualAttention
  void drawFaviconBadge(count)
  if (count <= 0) {
    stopTitleTicker()
    restoreTitle()
    return
  }
  if (document.hidden && visualAttentionEnabled) {
    startTitleTicker()
    return
  }
  stopTitleTicker()
  restoreTitle()
}

export function showDesktopNotification(payload: NotificationPayload) {
  ensureInitialized()
  if (typeof window === 'undefined' || !('Notification' in window)) {
    return
  }
  if (Notification.permission !== 'granted') {
    return
  }
  const notification = new Notification(payload.title, {
    body: payload.body,
    icon: payload.icon ?? undefined,
    tag: payload.tag,
  })
  notification.onclick = () => {
    window.focus()
    notification.close()
  }
  window.setTimeout(() => notification.close(), 4500)
}
