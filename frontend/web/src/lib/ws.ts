import { Client, type IMessage, type StompSubscription } from '@stomp/stompjs'
import type { WsEvent } from '../types'

const SHARED_SOCKET_SHUTDOWN_GRACE_MS = 4000

const sharedSocketState: {
  token: string | null
  client: Client | null
  refCount: number
  shutdownTimer: number | null
  connectListeners: Set<() => void>
} = {
  token: null,
  client: null,
  refCount: 0,
  shutdownTimer: null,
  connectListeners: new Set(),
}

function resolveWsUrl() {
  const explicit = import.meta.env.VITE_WS_URL
  if (explicit) {
    return explicit
  }
  const base = import.meta.env.VITE_API_BASE_URL
  if (base) {
    if (base.startsWith('https://')) {
      return `${base.replace('https://', 'wss://')}/ws`
    }
    return `${base.replace('http://', 'ws://')}/ws`
  }
  const { protocol, host } = window.location
  const wsProtocol = protocol === 'https:' ? 'wss:' : 'ws:'
  return `${wsProtocol}//${host}/ws`
}

function parseWsEvent(body: string): WsEvent {
  const parsed = JSON.parse(body) as Partial<WsEvent>
  return {
    type: typeof parsed.type === 'string' ? parsed.type : 'UNKNOWN',
    conversationId: typeof parsed.conversationId === 'number' ? parsed.conversationId : 0,
    payload: parsed.payload,
  }
}

function resolveUserEventDestination(token: string) {
  const payloadSegment = token.split('.')[1]
  if (!payloadSegment) {
    return '/user/queue/events'
  }
  try {
    const normalized = payloadSegment.replace(/-/g, '+').replace(/_/g, '/')
    const padded = normalized.padEnd(Math.ceil(normalized.length / 4) * 4, '=')
    const payload = JSON.parse(window.atob(padded)) as { sub?: unknown }
    const username = typeof payload.sub === 'string' ? payload.sub.trim() : ''
    if (username) {
      return `/topic/user.${username}.events`
    }
  } catch {
    // Fall back to the legacy destination if the token cannot be decoded.
  }
  return '/user/queue/events'
}

export type ChatSocket = {
  client: Client
  connect: (onConnected: () => void) => void
  subscribeConversation: (conversationId: number, handler: (event: WsEvent) => void) => StompSubscription
  subscribePresence: (handler: (event: WsEvent) => void) => StompSubscription
  subscribeUser: (handler: (event: WsEvent) => void) => StompSubscription
  sendMessage: (payload: unknown) => void
  markRead: (payload: unknown) => void
  recallMessage: (payload: unknown) => void
  updateTyping: (payload: unknown) => void
  inviteCall: (payload: unknown) => void
  respondCall: (payload: unknown) => void
  sendCallSignal: (payload: unknown) => void
  endCall: (payload: unknown) => void
  disconnect: () => void
}

function cancelSharedShutdown() {
  if (sharedSocketState.shutdownTimer !== null) {
    window.clearTimeout(sharedSocketState.shutdownTimer)
    sharedSocketState.shutdownTimer = null
  }
}

function notifySharedConnected() {
  sharedSocketState.connectListeners.forEach((listener) => {
    listener()
  })
}

function createSharedClient(token: string) {
  const authHeaders = {
    Authorization: `Bearer ${token}`,
    authorization: `Bearer ${token}`,
  }
  const client = new Client({
    brokerURL: resolveWsUrl(),
    reconnectDelay: 5000,
    connectHeaders: authHeaders,
  })
  client.onConnect = notifySharedConnected
  return client
}

function resetSharedClient() {
  sharedSocketState.client = null
  sharedSocketState.token = null
  sharedSocketState.connectListeners.clear()
  cancelSharedShutdown()
}

function ensureSharedClient(token: string) {
  if (sharedSocketState.client && sharedSocketState.token !== token) {
    void sharedSocketState.client.deactivate()
    resetSharedClient()
    sharedSocketState.refCount = 0
  }
  if (!sharedSocketState.client) {
    sharedSocketState.client = createSharedClient(token)
    sharedSocketState.token = token
  }
  cancelSharedShutdown()
  return sharedSocketState.client
}

function releaseSharedClient(client: Client) {
  sharedSocketState.refCount = Math.max(0, sharedSocketState.refCount - 1)
  if (sharedSocketState.refCount > 0) {
    return
  }
  cancelSharedShutdown()
  sharedSocketState.shutdownTimer = window.setTimeout(() => {
    if (sharedSocketState.refCount > 0 || sharedSocketState.client !== client) {
      return
    }
    void client.deactivate()
    resetSharedClient()
  }, SHARED_SOCKET_SHUTDOWN_GRACE_MS)
}

export function createChatSocket(token: string): ChatSocket {
  const client = ensureSharedClient(token)
  const authHeaders = {
    Authorization: `Bearer ${token}`,
    authorization: `Bearer ${token}`,
  }
  const userEventDestination = resolveUserEventDestination(token)
  sharedSocketState.refCount += 1
  let released = false
  let onConnected: (() => void) | null = null
  const ownedSubscriptions = new Set<StompSubscription>()

  function rememberSubscription(subscription: StompSubscription) {
    ownedSubscriptions.add(subscription)
    return subscription
  }

  return {
    client,
    connect(handler) {
      if (released) {
        return
      }
      onConnected = handler
      sharedSocketState.connectListeners.add(handler)
      cancelSharedShutdown()
      if (client.connected) {
        handler()
        return
      }
      if (!client.active) {
        client.activate()
      }
    },
    subscribeConversation(conversationId, handler) {
      return rememberSubscription(client.subscribe(`/topic/conversation.${conversationId}`, (message: IMessage) => {
        handler(parseWsEvent(message.body))
      }, authHeaders))
    },
    subscribePresence(handler) {
      return rememberSubscription(client.subscribe('/topic/presence', (message: IMessage) => {
        handler(parseWsEvent(message.body))
      }, authHeaders))
    },
    subscribeUser(handler) {
      return rememberSubscription(client.subscribe(userEventDestination, (message: IMessage) => {
        handler(parseWsEvent(message.body))
      }, authHeaders))
    },
    sendMessage(payload) {
      client.publish({
        destination: '/app/messages.send',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    markRead(payload) {
      client.publish({
        destination: '/app/messages.read',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    recallMessage(payload) {
      client.publish({
        destination: '/app/messages.recall',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    updateTyping(payload) {
      client.publish({
        destination: '/app/messages.typing',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    inviteCall(payload) {
      client.publish({
        destination: '/app/calls.invite',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    respondCall(payload) {
      client.publish({
        destination: '/app/calls.respond',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    sendCallSignal(payload) {
      client.publish({
        destination: '/app/calls.signal',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    endCall(payload) {
      client.publish({
        destination: '/app/calls.end',
        headers: authHeaders,
        body: JSON.stringify(payload),
      })
    },
    disconnect() {
      if (released) {
        return
      }
      released = true
      ownedSubscriptions.forEach((subscription) => subscription.unsubscribe())
      ownedSubscriptions.clear()
      if (onConnected) {
        sharedSocketState.connectListeners.delete(onConnected)
      }
      releaseSharedClient(client)
    },
  }
}
