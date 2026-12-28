package com.agtxx.app.module.chat.controller;

import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.chat.dto.ChatSendPayload;
import com.agtxx.app.module.chat.entity.ChatMessage;
import com.agtxx.app.module.chat.mapper.MessageMapper;
import com.agtxx.app.module.chat.service.ChatService;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.service.SessionService;
import com.agtxx.app.security.FixSwitch;
import com.agtxx.app.security.WsPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** STOMP 发送入口：/app/chat.send → 落库 → 广播 /topic/session/{id} */
@Controller
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    /** S5：单会话消息数上限，达到后强制引导转工单 */
    private static final int MAX_MESSAGES_PER_SESSION = 5000;
    /** S2：单条消息正文上限（超出截断并告警） */
    private static final int MAX_CONTENT_LENGTH = 4000;

    private final ChatService chatService;
    private final SessionService sessionService;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuditService auditService;
    private final FixSwitch fix;
    private final MessageMapper messageMapper;

    public ChatController(ChatService chatService, SessionService sessionService,
                          SimpMessagingTemplate messagingTemplate, AuditService auditService,
                          FixSwitch fix, MessageMapper messageMapper) {
        this.chatService = chatService;
        this.sessionService = sessionService;
        this.messagingTemplate = messagingTemplate;
        this.auditService = auditService;
        this.fix = fix;
        this.messageMapper = messageMapper;
    }

    @MessageMapping("/chat.send")
    public void send(@Payload ChatSendPayload p, SimpMessageHeaderAccessor header) {
        WsPrincipal principal = header.getUser() instanceof WsPrincipal wp ? wp : null;
        if (principal == null) {
            throw new MessagingException("UNAUTHORIZED 连接未绑定身份");
        }
        if (p == null || p.sessionId() == null) {
            throw new MessagingException("BAD_REQUEST 缺少 sessionId");
        }
        ChatSession s = sessionService.get(p.sessionId());
        // 会话归属与状态：两个版本都校验（V2 只与"发送者身份从哪来"有关）
        if (!sessionService.isParticipant(s, principal)) {
            auditService.log("STOMP", principal.getName(), "AUTH_FAIL", "SEND /app/chat.send", "DENY",
                    "非会话参与者 session=" + p.sessionId());
            throw new MessagingException("FORBIDDEN 无权向该会话发送消息");
        }
        if ("CLOSED".equals(s.getStatus())) {
            throw new MessagingException("CONFLICT 会话已关闭");
        }
        if (messageMapper.maxSeq(s.getId()) >= MAX_MESSAGES_PER_SESSION) {
            throw new MessagingException("CONFLICT 会话消息数已达 " + MAX_MESSAGES_PER_SESSION + " 上限，请转工单继续处理");
        }

        String senderType;
        Long senderId;
        String senderName;
        if (!fix.on("V2")) {
            // ===== VULN-V2 植入点：发送者身份直接取消息体，服务端不覆盖 =====
            senderType = p.role() != null ? p.role() : principal.getRole();
            senderId = p.senderId() != null ? p.senderId()
                    : (principal.getUserId() != null ? principal.getUserId() : principal.getGuestSessionId());
            senderName = p.displayName() != null ? p.displayName() : principal.getDisplayName();
        } else {
            // ===== FIX-V2：senderId/role 只来自 Principal；消息体里带不一致的身份直接 ERROR 拒绝 =====
            senderType = principal.getRole();
            senderId = principal.getKind() == WsPrincipal.Kind.USER ? principal.getUserId() : principal.getGuestSessionId();
            senderName = principal.getDisplayName();
            boolean forgedId = p.senderId() != null && !Objects.equals(p.senderId(), senderId);
            boolean forgedRole = p.role() != null && !p.role().isBlank() && !p.role().equalsIgnoreCase(senderType);
            if (forgedId || forgedRole) {
                throw new MessagingException("FORBIDDEN 消息体身份与连接主体不一致");
            }
        }

        String content = p.content() == null ? "" : p.content();
        if (content.isEmpty()) {
            throw new MessagingException("BAD_REQUEST 消息内容不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            log.warn("message truncated: session={} principal={} length={}", s.getId(), principal.getName(), content.length());
            content = content.substring(0, MAX_CONTENT_LENGTH);
        }
        if (fix.on("V3")) {
            // ===== FIX-V3：入库前按白名单净化（无 style / on* / img / script） =====
            content = chatService.sanitizeHtml(content);
        }
        // ===== VULN-V3 植入点：原始 HTML 原样入库、原样广播，前端 v-html 直接渲染 =====

        String traceId = "ws-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        ChatMessage m = chatService.append(s.getId(), senderType, senderId, senderName, content,
                p.contentType() == null ? "TEXT" : p.contentType(), traceId);
        chatService.touchActive(s);

        messagingTemplate.convertAndSend("/topic/session/" + s.getId(), view(m));
        auditService.logWithTrace(traceId, "STOMP", principal.getName(), "CHAT_SEND", "/app/chat.send", "OK",
                "session=" + s.getId() + " seq=" + m.getSeq() + " type=" + senderType);
    }

    private Map<String, Object> view(ChatMessage m) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", m.getId());
        v.put("sessionId", m.getSessionId());
        v.put("seq", m.getSeq());
        v.put("senderType", m.getSenderType());
        v.put("senderId", m.getSenderId());
        v.put("senderName", m.getSenderName());
        v.put("content", m.getContent());
        v.put("contentType", m.getContentType());
        v.put("traceId", m.getTraceId());
        v.put("createdAt", m.getCreatedAt() == null ? null : m.getCreatedAt().toString());
        return v;
    }
}
