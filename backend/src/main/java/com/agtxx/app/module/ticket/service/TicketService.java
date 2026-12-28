package com.agtxx.app.module.ticket.service;

import com.agtxx.app.common.BizException;
import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.mapper.SessionMapper;
import com.agtxx.app.module.ticket.entity.Ticket;
import com.agtxx.app.module.ticket.mapper.TicketMapper;
import com.agtxx.app.security.AuthContext;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class TicketService {

    /** 工单状态机：OPEN → PROCESSING → RESOLVED → CLOSED */
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "OPEN", Set.of("PROCESSING", "CLOSED"),
            "PROCESSING", Set.of("RESOLVED", "CLOSED"),
            "RESOLVED", Set.of("CLOSED"),
            "CLOSED", Set.of());

    private final TicketMapper ticketMapper;
    private final SessionMapper sessionMapper;
    private final AuditService auditService;

    public TicketService(TicketMapper ticketMapper, SessionMapper sessionMapper, AuditService auditService) {
        this.ticketMapper = ticketMapper;
        this.sessionMapper = sessionMapper;
        this.auditService = auditService;
    }

    public List<Ticket> listFor(AuthContext.CurrentUser u) {
        String role = com.agtxx.app.module.session.service.SessionService.roleOf(u);
        LambdaQueryWrapper<Ticket> q = new LambdaQueryWrapper<>();
        if ("SUPERVISOR".equals(role) || "ADMIN".equals(role)) {
            q.orderByDesc(Ticket::getId);
        } else if ("AGENT".equals(role)) {
            q.eq(Ticket::getAssigneeId, u.userId()).orderByDesc(Ticket::getId);
        } else {
            List<Long> ids = sessionMapper.selectList(new LambdaQueryWrapper<ChatSession>()
                            .eq(ChatSession::getCustomerId, u.userId()))
                    .stream().map(ChatSession::getId).toList();
            if (ids.isEmpty()) {
                return List.of();
            }
            q.in(Ticket::getSessionId, ids).orderByDesc(Ticket::getId);
        }
        return ticketMapper.selectList(q);
    }

    public Ticket updateStatus(Long id, String target, AuthContext.CurrentUser u) {
        Ticket t = ticketMapper.selectById(id);
        if (t == null) {
            throw new BizException(404, "工单不存在");
        }
        String role = com.agtxx.app.module.session.service.SessionService.roleOf(u);
        if (!"AGENT".equals(role) && !"SUPERVISOR".equals(role) && !"ADMIN".equals(role)) {
            throw new BizException(403, "仅客服或主管可流转工单");
        }
        if ("AGENT".equals(role) && !Objects.equals(t.getAssigneeId(), u.userId())) {
            throw new BizException(403, "非本工单受理人不可流转");
        }
        String to = target == null ? "" : target.trim().toUpperCase();
        Set<String> allowed = TRANSITIONS.getOrDefault(t.getStatus(), Set.of());
        if (!allowed.contains(to)) {
            throw new BizException(409, "工单状态不允许从 " + t.getStatus() + " 迁移到 " + to);
        }
        t.setStatus(to);
        t.setUpdatedAt(LocalDateTime.now());
        ticketMapper.updateById(t);
        auditService.log("HTTP", u.username(), "TICKET_TRANSITION", "/api/tickets/" + id + "/status", "OK", t.getStatus());
        return ticketMapper.selectById(id);
    }
}
