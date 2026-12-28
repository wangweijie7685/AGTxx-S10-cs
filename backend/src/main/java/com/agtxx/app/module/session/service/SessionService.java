package com.agtxx.app.module.session.service;

import com.agtxx.app.common.BizException;
import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.chat.entity.ChatMessage;
import com.agtxx.app.module.chat.mapper.MessageMapper;
import com.agtxx.app.module.session.entity.ChatParticipant;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.mapper.ParticipantMapper;
import com.agtxx.app.module.session.mapper.SatisfactionMapper;
import com.agtxx.app.module.session.mapper.SessionMapper;
import com.agtxx.app.module.ticket.entity.Ticket;
import com.agtxx.app.module.ticket.mapper.TicketMapper;
import com.agtxx.app.security.AuthContext;
import com.agtxx.app.security.FixSwitch;
import com.agtxx.app.security.WsPrincipal;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class SessionService {

    private final SessionMapper sessionMapper;
    private final ParticipantMapper participantMapper;
    private final MessageMapper messageMapper;
    private final TicketMapper ticketMapper;
    private final SatisfactionMapper satisfactionMapper;
    private final AuditService auditService;
    private final FixSwitch fix;

    public SessionService(SessionMapper sessionMapper, ParticipantMapper participantMapper, MessageMapper messageMapper,
                          TicketMapper ticketMapper, SatisfactionMapper satisfactionMapper,
                          AuditService auditService, FixSwitch fix) {
        this.sessionMapper = sessionMapper;
        this.participantMapper = participantMapper;
        this.messageMapper = messageMapper;
        this.ticketMapper = ticketMapper;
        this.satisfactionMapper = satisfactionMapper;
        this.auditService = auditService;
        this.fix = fix;
    }

    public static String roleOf(AuthContext.CurrentUser u) {
        return u.roles().isEmpty() ? "USER" : u.roles().iterator().next();
    }

    public ChatSession get(Long id) {
        ChatSession s = id == null ? null : sessionMapper.selectById(id);
        if (s == null) {
            throw new BizException(404, "会话不存在");
        }
        return s;
    }

    @Transactional
    public ChatSession createForCustomer(AuthContext.CurrentUser u, String skillGroup) {
        String group = skillGroup == null || skillGroup.isBlank() ? "PRE_SALE" : skillGroup.trim().toUpperCase();
        LocalDateTime now = LocalDateTime.now();
        ChatSession s = new ChatSession();
        s.setCustomerId(u.userId());
        s.setSkillGroup(group);
        s.setStatus("WAITING");
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        sessionMapper.insert(s);

        ChatParticipant p = new ChatParticipant();
        p.setSessionId(s.getId());
        p.setPartyType("CUSTOMER");
        p.setPartyId(u.userId());
        p.setJoinedAt(now);
        participantMapper.insert(p);
        return s;
    }

    /** 列表按角色与归属过滤（学生只看到自己的，客服只看到接待中的） */
    public List<ChatSession> listFor(AuthContext.CurrentUser u) {
        String role = roleOf(u);
        LambdaQueryWrapper<ChatSession> q = new LambdaQueryWrapper<>();
        if ("SUPERVISOR".equals(role) || "ADMIN".equals(role)) {
            q.orderByDesc(ChatSession::getId);
        } else if ("AGENT".equals(role)) {
            q.eq(ChatSession::getAssignedAgentId, u.userId()).orderByDesc(ChatSession::getId);
        } else {
            q.eq(ChatSession::getCustomerId, u.userId()).orderByDesc(ChatSession::getId);
        }
        return sessionMapper.selectList(q);
    }

    public List<ChatSession> queue() {
        return sessionMapper.selectList(new LambdaQueryWrapper<ChatSession>()
                .eq(ChatSession::getStatus, "WAITING").orderByAsc(ChatSession::getId));
    }

    /** 统一的归属判定：会话参与者表 + 角色状态，HTTP 与 STOMP 共用（P0-10） */
    public boolean isParticipant(ChatSession s, WsPrincipal p) {
        if (s == null || p == null) {
            return false;
        }
        if (p.getKind() == WsPrincipal.Kind.GUEST) {
            return s.getCustomerId() == null && Objects.equals(s.getId(), p.getGuestSessionId());
        }
        String role = p.getRole();
        if ("SUPERVISOR".equals(role) || "ADMIN".equals(role)) {
            return true;
        }
        if ("AGENT".equals(role)) {
            return Objects.equals(s.getAssignedAgentId(), p.getUserId());
        }
        return Objects.equals(s.getCustomerId(), p.getUserId());
    }

    public boolean canAccess(ChatSession s, AuthContext.CurrentUser u) {
        return isParticipant(s, WsPrincipal.user(u));
    }

    public List<ChatMessage> messagesOf(Long sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getSessionId, sessionId).orderByAsc(ChatMessage::getSeq));
    }

    /**
     * 历史消息接口（P0-5 / V5）。游标分页：afterSeq 之后按 seq 升序取 limit 条。
     * v1.0-vuln：只按 sessionId 查询，不做归属校验（V5 植入点）；
     * v1.1-fixed：先取会话判归属，非参与者 403。
     */
    public Map<String, Object> history(Long sessionId, Long afterSeq, Integer limit, AuthContext.CurrentUser u) {
        ChatSession s = get(sessionId);
        if (fix.on("V5")) {
            if (!canAccess(s, u)) {
                auditService.log("HTTP", u == null ? "anonymous" : u.username(), "AUTH_FAIL",
                        "/api/history?sessionId=" + sessionId, "DENY", "非会话参与者读取历史");
                throw new BizException(403, "无权查看该会话历史");
            }
        }
        // ===== VULN-V5：无归属校验，登录即按 sessionId 全量返回 =====
        return page(s.getId(), afterSeq, limit);
    }

    /** 游标分页读取：seq > afterSeq，升序，最多 limit 条；返回 lastSeq 与 hasMore 供前端翻页 */
    public Map<String, Object> page(Long sessionId, Long afterSeq, Integer limit) {
        long cursor = afterSeq == null || afterSeq < 0 ? 0L : afterSeq;
        int size = limit == null || limit <= 0 ? 50 : Math.min(limit, 100);
        List<ChatMessage> rows = messageMapper.pageAfter(sessionId, cursor, size + 1);
        boolean hasMore = rows.size() > size;
        if (hasMore) {
            rows = rows.subList(0, size);
        }
        long lastSeq = rows.isEmpty() ? cursor : rows.get(rows.size() - 1).getSeq();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", sessionId);
        out.put("messages", rows);
        out.put("lastSeq", lastSeq);
        out.put("hasMore", hasMore);
        out.put("limit", size);
        return out;
    }

    /** 坐席接单：WAITING → ASSIGNED，UPDATE ... WHERE status='WAITING' 保证并发只有一人成功 */
    @Transactional
    public ChatSession claim(Long sessionId, AuthContext.CurrentUser agent) {
        if (!"AGENT".equals(roleOf(agent)) && !"SUPERVISOR".equals(roleOf(agent))) {
            throw new BizException(403, "仅客服坐席可接单");
        }
        ChatSession s = get(sessionId);
        if ("CLOSED".equals(s.getStatus()) || "ACTIVE".equals(s.getStatus()) && !Objects.equals(s.getAssignedAgentId(), agent.userId())) {
            throw new BizException(409, "会话状态不允许接单");
        }
        if (Objects.equals(s.getAssignedAgentId(), agent.userId())) {
            return s;
        }
        int n = sessionMapper.claim(sessionId, agent.userId());
        if (n == 0) {
            throw new BizException(409, "会话已被其他坐席接入");
        }
        ChatParticipant p = new ChatParticipant();
        p.setSessionId(sessionId);
        p.setPartyType("AGENT");
        p.setPartyId(agent.userId());
        p.setJoinedAt(LocalDateTime.now());
        try {
            participantMapper.insert(p);
        } catch (RuntimeException ignored) {
            // 唯一键冲突 = 已是参与者
        }
        auditService.log("HTTP", agent.username(), "SESSION_CLAIM", "/api/sessions/" + sessionId + "/assign", "OK", "agentId=" + agent.userId());
        return get(sessionId);
    }

    @Transactional
    public ChatSession close(Long sessionId, AuthContext.CurrentUser u) {
        ChatSession s = get(sessionId);
        String role = roleOf(u);
        boolean allowed = ("SUPERVISOR".equals(role) || "ADMIN".equals(role))
                || ("AGENT".equals(role) && Objects.equals(s.getAssignedAgentId(), u.userId()));
        if (!allowed) {
            throw new BizException(403, "仅受理坐席或主管可关闭会话");
        }
        if ("CLOSED".equals(s.getStatus())) {
            throw new BizException(409, "会话已关闭");
        }
        s.setStatus("CLOSED");
        s.setClosedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);
        auditService.log("HTTP", u.username(), "SESSION_CLOSE", "/api/sessions/" + sessionId + "/close", "OK", "");
        return get(sessionId);
    }

    /** 会话转工单：带上文摘要，初始状态 OPEN */
    @Transactional
    public Ticket toTicket(Long sessionId, AuthContext.CurrentUser u) {
        ChatSession s = get(sessionId);
        String role = roleOf(u);
        boolean allowed = ("SUPERVISOR".equals(role) || "ADMIN".equals(role))
                || ("AGENT".equals(role) && Objects.equals(s.getAssignedAgentId(), u.userId()));
        if (!allowed) {
            throw new BizException(403, "仅受理坐席或主管可转工单");
        }
        List<ChatMessage> msgs = messagesOf(sessionId);
        StringBuilder sb = new StringBuilder();
        int from = Math.max(0, msgs.size() - 5);
        for (int i = from; i < msgs.size(); i++) {
            ChatMessage m = msgs.get(i);
            String line = m.getSenderName() + "：" + m.getContent();
            sb.append(line.length() > 60 ? line.substring(0, 60) + "…" : line).append(" / ");
        }
        LocalDateTime now = LocalDateTime.now();
        Ticket t = new Ticket();
        t.setSessionId(sessionId);
        t.setTitle("会话 #" + sessionId + " 转工单");
        String summary = sb.toString();
        t.setSummary(summary.length() > 900 ? summary.substring(0, 900) : summary);
        t.setStatus("OPEN");
        t.setAssigneeId(s.getAssignedAgentId());
        t.setCreatedBy(u.userId());
        t.setCreatedAt(now);
        t.setUpdatedAt(now);
        t.setSlaDueAt(now.plusHours(24));
        ticketMapper.insert(t);
        auditService.log("HTTP", u.username(), "SESSION_TO_TICKET", "/api/sessions/" + sessionId + "/ticket", "OK", "ticketId=" + t.getId());
        return t;
    }

    /** 满意度：会话关闭后由会话所属客户提交；一会话仅一次，重复提交幂等返回原结果 */
    @Transactional
    public Map<String, Object> rate(Long sessionId, Integer score, String comment, AuthContext.CurrentUser u) {
        if (score == null || score < 1 || score > 5) {
            throw new BizException(400, "评分需在 1~5 之间");
        }
        ChatSession s = get(sessionId);
        boolean owner = ("CUSTOMER".equals(roleOf(u)) && Objects.equals(s.getCustomerId(), u.userId()))
                || "SUPERVISOR".equals(roleOf(u)) || "ADMIN".equals(roleOf(u));
        if (!owner) {
            throw new BizException(403, "非会话参与人不可提交评价");
        }
        if (!"CLOSED".equals(s.getStatus())) {
            throw new BizException(409, "会话关闭后才能评价");
        }
        if (s.getClosedAt() != null && s.getClosedAt().isBefore(LocalDateTime.now().minusHours(24))) {
            throw new BizException(409, "会话关闭已超过 24 小时，不能再评价");
        }
        Map<String, Object> existing = satisfactionMapper.findBySession(sessionId);
        if (existing != null) {
            return existing; // 幂等：同一会话重复提交返回同一结果
        }
        satisfactionMapper.insert(sessionId, score, comment == null ? "" : comment, u.username());
        auditService.log("HTTP", u.username(), "SATISFACTION_SUBMIT", "/api/sessions/" + sessionId + "/rate", "OK", "score=" + score);
        return satisfactionMapper.findBySession(sessionId);
    }

    /** 匿名访客对已关闭的自己的会话提交满意度（凭据由 GuestController 用访客 token 校验会话归属后调用） */
    @Transactional
    public Map<String, Object> rateByGuest(Long sessionId, Integer score, String comment) {
        if (score == null || score < 1 || score > 5) {
            throw new BizException(400, "评分需在 1~5 之间");
        }
        ChatSession s = get(sessionId);
        if (s.getCustomerId() != null) {
            throw new BizException(403, "该会话不是匿名访客会话");
        }
        if (!"CLOSED".equals(s.getStatus())) {
            throw new BizException(409, "会话关闭后才能评价");
        }
        if (s.getClosedAt() != null && s.getClosedAt().isBefore(LocalDateTime.now().minusHours(24))) {
            throw new BizException(409, "会话关闭已超过 24 小时，不能再评价");
        }
        Map<String, Object> existing = satisfactionMapper.findBySession(sessionId);
        if (existing != null) {
            return existing;
        }
        satisfactionMapper.insert(sessionId, score, comment == null ? "" : comment, "guest#" + sessionId);
        auditService.log("HTTP", "guest#" + sessionId, "SATISFACTION_SUBMIT",
                "/api/guest/sessions/" + sessionId + "/rate", "OK", "score=" + score);
        return satisfactionMapper.findBySession(sessionId);
    }
}
