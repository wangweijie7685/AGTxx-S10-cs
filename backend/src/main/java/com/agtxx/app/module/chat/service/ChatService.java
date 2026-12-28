package com.agtxx.app.module.chat.service;

import com.agtxx.app.module.chat.entity.ChatMessage;
import com.agtxx.app.module.chat.mapper.MessageMapper;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.mapper.SessionMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class ChatService {

    /** v1.1-fixed 富文本白名单：p/br/b/strong/i/em/ul/ol/li/a[href=http(s)]，无 style、无 on*、无 img、无 script */
    private static final Safelist SAFE_HTML = Safelist.none()
            .addTags("p", "br", "b", "strong", "i", "em", "ul", "ol", "li", "a")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https");

    private final MessageMapper messageMapper;
    private final SessionMapper sessionMapper;
    /** 单实例演示用锁：保证同一秒并发发消息时 seq 仍单调无空洞；集群部署应换 Redis INCR（文档已说明） */
    private final Object seqLock = new Object();

    public ChatService(MessageMapper messageMapper, SessionMapper sessionMapper) {
        this.messageMapper = messageMapper;
        this.sessionMapper = sessionMapper;
    }

    public ChatMessage append(Long sessionId, String senderType, Long senderId, String senderName,
                               String content, String contentType, String traceId) {
        synchronized (seqLock) {
            int seq = messageMapper.maxSeq(sessionId) + 1;
            ChatMessage m = new ChatMessage();
            m.setSessionId(sessionId);
            m.setSeq(seq);
            m.setSenderType(senderType);
            m.setSenderId(senderId);
            m.setSenderName(senderName == null ? "" : senderName);
            m.setContent(content);
            m.setContentType(contentType == null ? "TEXT" : contentType);
            m.setTraceId(traceId);
            m.setCreatedAt(LocalDateTime.now()); // 时间一律服务端时间（P0-4）
            messageMapper.insert(m);
            return m;
        }
    }

    /** 坐席第一次发言时把 ASSIGNED 推进为 ACTIVE（状态机允许的迁移） */
    public void touchActive(ChatSession s) {
        if ("ASSIGNED".equals(s.getStatus())) {
            s.setStatus("ACTIVE");
            s.setUpdatedAt(LocalDateTime.now());
            sessionMapper.updateById(s);
        }
    }

    public String sanitizeHtml(String raw) {
        return Jsoup.clean(raw == null ? "" : raw, "", SAFE_HTML, new Document.OutputSettings().prettyPrint(false));
    }
}
