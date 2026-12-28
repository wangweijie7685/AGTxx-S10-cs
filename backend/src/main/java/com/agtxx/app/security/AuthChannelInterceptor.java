package com.agtxx.app.security;

import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.service.GuestService;
import com.agtxx.app.module.session.service.SessionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STOMP 帧级鉴权（P0-2 / V1）：
 *  - CONNECT：解析 Authorization 头里的 JWT 或匿名访客 token，写入连接级 Principal；失败直接拒绝
 *  - SUBSCRIBE：v1.0-vuln 只做正则取 id 就放行（V1 植入点）；v1.1-fixed 逐帧反查会话参与者
 *  - 基线（两版本都生效，S5）：单连接订阅数上限 20；所有拒绝都落审计 AUTH_FAIL
 */
@Component
public class AuthChannelInterceptor implements ChannelInterceptor {

    private static final Pattern SESSION_TOPIC = Pattern.compile("^/topic/session/(\\d+)$");
    /** S5：单连接订阅目的地数量上限 */
    public static final int MAX_SUBSCRIPTIONS_PER_CONNECTION = 20;
    /** S5：单人消息速率上限 10 条 / 10 秒 */
    public static final int RATE_LIMIT_PER_WINDOW = 10;
    private static final long RATE_WINDOW_MS = 10_000L;

    private final JwtService jwtService;
    private final GuestService guestService;
    private final SessionService sessionService;
    private final FixSwitch fix;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    /** simpSessionId → 该连接当前订阅的目的地集合 */
    private final Map<String, Set<String>> subscriptions = new ConcurrentHashMap<>();
    /** principal → 最近 10 秒内的发送时间戳（滑动窗口限流） */
    private final Map<String, Deque<Long>> rateBuckets = new ConcurrentHashMap<>();

    public AuthChannelInterceptor(JwtService jwtService, GuestService guestService,
                                  SessionService sessionService, FixSwitch fix, AuditService auditService) {
        this.jwtService = jwtService;
        this.guestService = guestService;
        this.sessionService = sessionService;
        this.fix = fix;
        this.auditService = auditService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor acc = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (acc == null || acc.getCommand() == null) {
            return message;
        }
        StompCommand cmd = acc.getCommand();
        if (cmd == StompCommand.CONNECT) {
            bindPrincipal(acc);
        } else if (cmd == StompCommand.SUBSCRIBE) {
            authorizeSubscribe(acc);
        } else if (cmd == StompCommand.UNSUBSCRIBE) {
            releaseSubscription(acc);
        } else if (cmd == StompCommand.SEND) {
            authorizeSend(acc, message);
        } else if (cmd == StompCommand.DISCONNECT) {
            releaseConnection(acc);
        }
        return message;
    }

    private void bindPrincipal(StompHeaderAccessor acc) {
        String raw = firstHeader(acc, "Authorization", "authorization");
        if (raw == null || raw.isBlank()) {
            auditService.log("STOMP", "anonymous", "AUTH_FAIL", "/ws CONNECT", "DENY", "缺少 Authorization 头");
            throw new MessagingException("UNAUTHORIZED CONNECT 缺少 Authorization 头");
        }
        String token = raw.startsWith("Bearer ") ? raw.substring(7).trim() : raw.trim();
        WsPrincipal principal;
        try {
            principal = WsPrincipal.user(jwtService.parse(token));
        } catch (RuntimeException notJwt) {
            // 不是 JWT → 按匿名访客 token 解析；无效则 401 语义拒绝（抛异常 → ERROR 帧）
            try {
                Long sid = guestService.resolveSessionId(token);
                principal = WsPrincipal.guest(sid);
            } catch (RuntimeException e) {
                auditService.log("STOMP", "anonymous", "AUTH_FAIL", "/ws CONNECT", "DENY", "访客凭据无效");
                throw new MessagingException("UNAUTHORIZED 访客凭据无效");
            }
        }
        acc.setUser(principal);
    }

    private void authorizeSubscribe(StompHeaderAccessor acc) {
        String dest = acc.getDestination();
        if (dest == null) {
            return;
        }
        // 基线 S5：单连接订阅数上限 20（按 simpSessionId 统计，两版本都生效）
        String wsId = acc.getSessionId();
        if (wsId != null) {
            Set<String> subs = subscriptions.computeIfAbsent(wsId, k -> ConcurrentHashMap.newKeySet());
            subs.add(dest);
            if (subs.size() > MAX_SUBSCRIPTIONS_PER_CONNECTION) {
                auditService.log("STOMP", actorOf(acc), "AUTH_FAIL", "SUBSCRIBE " + dest, "DENY",
                        "单连接订阅数超过 " + MAX_SUBSCRIPTIONS_PER_CONNECTION);
                subs.remove(dest);
                throw new MessagingException("TOO_MANY_SUBSCRIPTIONS 单连接订阅数上限 " + MAX_SUBSCRIPTIONS_PER_CONNECTION);
            }
        }
        Matcher m = SESSION_TOPIC.matcher(dest);
        if (!m.matches()) {
            return;
        }
        if (!fix.on("V1")) {
            // ===== VULN-V1 植入点：只在 CONNECT 校验过 token，SUBSCRIBE 拿到 id 直接放行 =====
            return;
        }
        // ===== FIX-V1：每条 SUBSCRIBE 都反查该会话是否属于当前 Principal =====
        WsPrincipal principal = acc.getUser() instanceof WsPrincipal wp ? wp : null;
        if (principal == null) {
            auditService.log("STOMP", "anonymous", "AUTH_FAIL", "SUBSCRIBE " + dest, "DENY", "连接未绑定身份");
            throw new MessagingException("UNAUTHORIZED 未绑定身份");
        }
        Long sid = Long.valueOf(m.group(1));
        ChatSession s;
        try {
            s = sessionService.get(sid);
        } catch (RuntimeException e) {
            throw new MessagingException("NOT_FOUND 会话不存在");
        }
        if (!sessionService.isParticipant(s, principal)) {
            auditService.log("STOMP", principal.getName(), "AUTH_FAIL", "SUBSCRIBE " + dest, "DENY", "非会话参与者");
            throw new MessagingException("FORBIDDEN 无权订阅该会话");
        }
    }

    /**
     * 发送帧身份校验（V2）：
     * fixed 版在入站拦截器就把"消息体里伪造 senderId / role"的 SEND 打成 ERROR 帧并断开；
     * vuln 版不做任何判定，交给控制器直接取消息体字段。
     */
    private void authorizeSend(StompHeaderAccessor acc, Message<?> message) {
        String dest = acc.getDestination();
        if (dest == null || !dest.startsWith("/app/chat.send")) {
            return;
        }
        WsPrincipal p = acc.getUser() instanceof WsPrincipal wp ? wp : null;
        if (p == null) {
            throw new MessagingException("UNAUTHORIZED 未绑定身份");
        }
        // 基线 S5：发送速率限制 10 条/10 秒（两版本都生效；放在 preSend 才能回可观测的 ERROR 帧）
        if (!allowSend(p.getName())) {
            auditService.log("STOMP", p.getName(), "AUTH_FAIL", "SEND " + dest, "DENY",
                    "速率超限：10 秒内超过 " + RATE_LIMIT_PER_WINDOW + " 条");
            throw new MessagingException("TOO_MANY_REQUESTS 发送过快：10 秒内最多 " + RATE_LIMIT_PER_WINDOW + " 条");
        }
        if (!fix.on("V2")) {
            return;
        }
        JsonNode body;
        try {
            Object payload = message.getPayload();
            body = payload instanceof byte[] b ? objectMapper.readTree(b) : objectMapper.readTree(String.valueOf(payload));
        } catch (Exception e) {
            return;
        }
        Long expectedId = p.getKind() == WsPrincipal.Kind.USER ? p.getUserId() : p.getGuestSessionId();
        String expectedRole = p.getRole();
        if (body.hasNonNull("senderId") && body.get("senderId").asLong() != expectedId) {
            auditService.log("STOMP", p.getName(), "AUTH_FAIL", "SEND " + dest, "DENY", "消息体 senderId 与连接主体不一致");
            throw new MessagingException("FORBIDDEN 消息体身份与连接主体不一致");
        }
        if (body.hasNonNull("role") && !body.get("role").asText().isBlank()
                && !body.get("role").asText().equalsIgnoreCase(expectedRole)) {
            auditService.log("STOMP", p.getName(), "AUTH_FAIL", "SEND " + dest, "DENY", "消息体 role 与连接主体不一致");
            throw new MessagingException("FORBIDDEN 消息体身份与连接主体不一致");
        }
    }

    /** 滑动窗口限流：同一主体 10 秒内最多 10 条 */
    private boolean allowSend(String key) {
        long now = System.currentTimeMillis();
        Deque<Long> q = rateBuckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > RATE_WINDOW_MS) {
                q.pollFirst();
            }
            if (q.size() >= RATE_LIMIT_PER_WINDOW) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }

    private void releaseSubscription(StompHeaderAccessor acc) {
        String wsId = acc.getSessionId();
        if (wsId == null) {
            return;
        }
        Set<String> subs = subscriptions.get(wsId);
        if (subs != null) {
            subs.remove(acc.getDestination());
        }
    }

    private void releaseConnection(StompHeaderAccessor acc) {
        String wsId = acc.getSessionId();
        if (wsId != null) {
            subscriptions.remove(wsId);
        }
    }

    private String actorOf(StompHeaderAccessor acc) {
        return acc.getUser() instanceof WsPrincipal wp ? wp.getName() : "anonymous";
    }

    private String firstHeader(StompHeaderAccessor acc, String... names) {
        for (String n : names) {
            List<String> v = acc.getNativeHeader(n);
            if (v != null && !v.isEmpty()) {
                return v.get(0);
            }
        }
        return null;
    }
}
