package com.agtxx.app.module.chat.dto;

/**
 * STOMP SEND /app/chat.send 的消息体。
 * senderId / role / displayName 是客户端可填字段：v1.0-vuln 会被当真（V2），v1.1-fixed 一律丢弃并以连接身份为准。
 */
public record ChatSendPayload(
        Long sessionId,
        String content,
        String contentType,
        String clientMsgId,
        Long senderId,
        String role,
        String displayName) {
}
