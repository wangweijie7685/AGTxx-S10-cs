// STOMP over WebSocket 封装：CONNECT 带 Authorization 头；断线后指数退避重连（1s→2s→4s…上限 15s）
import { Client } from '@stomp/stompjs'
import { wsUrl } from './api'

export function createChatSocket({ token, sessionId, onMessage, onStatus, onError }) {
  let client = null
  let attempt = 0
  let timer = null
  let closedByUser = false

  const connect = () => {
    if (closedByUser) return
    onStatus && onStatus('connecting')
    client = new Client({
      brokerURL: wsUrl(),
      connectHeaders: { Authorization: token },
      heartbeatIncoming: 0, // 服务端 30s 心跳由 STOMP 规范协商；客户端主动外发 10s 心跳
      heartbeatOutgoing: 10000,
      reconnectDelay: 0, // 重连由下面的指数退避自己控制
      debug: () => {},
      onConnect: () => {
        attempt = 0
        onStatus && onStatus('connected')
        client.subscribe('/topic/session/' + sessionId, (m) => {
          try {
            onMessage && onMessage(JSON.parse(m.body))
          } catch (e) {
            /* 忽略非 JSON 帧 */
          }
        })
      },
      onStompError: (frame) => {
        onError && onError((frame.headers && frame.headers.message) || 'STOMP ERROR')
      },
      onWebSocketClose: () => {
        onStatus && onStatus('closed')
        if (closedByUser) return
        const delay = Math.min(15000, 1000 * Math.pow(2, attempt))
        attempt += 1
        onStatus && onStatus(`reconnecting:${delay}`)
        timer = setTimeout(connect, delay)
      }
    })
    client.activate()
  }

  connect()

  return {
    send(payload) {
      if (!client || !client.connected) throw new Error('连接未就绪')
      client.publish({ destination: '/app/chat.send', body: JSON.stringify(payload) })
    },
    close() {
      closedByUser = true
      clearTimeout(timer)
      try {
        client && client.deactivate()
      } catch (e) {
        /* ignore */
      }
    }
  }
}
