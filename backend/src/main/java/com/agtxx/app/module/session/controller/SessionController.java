package com.agtxx.app.module.session.controller;

import com.agtxx.app.common.BizException;
import com.agtxx.app.common.Result;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.service.SessionService;
import com.agtxx.app.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    private AuthContext.CurrentUser cu() {
        AuthContext.CurrentUser u = AuthContext.current();
        if (u == null) {
            throw new BizException(401, "未登录");
        }
        return u;
    }

    @GetMapping("/sessions")
    public Result<List<ChatSession>> list() {
        return Result.ok(sessionService.listFor(cu()));
    }

    /** 登录客户发起会话 */
    @PostMapping("/sessions")
    public Result<ChatSession> create(@RequestBody(required = false) Map<String, Object> body) {
        String group = body == null || body.get("skillGroup") == null ? null : String.valueOf(body.get("skillGroup"));
        return Result.ok(sessionService.createForCustomer(cu(), group));
    }

    @GetMapping("/sessions/{id}")
    public Result<ChatSession> detail(@PathVariable Long id) {
        ChatSession s = sessionService.get(id);
        if (!sessionService.canAccess(s, cu())) {
            throw new BizException(403, "无权查看该会话");
        }
        return Result.ok(s);
    }

    /** 历史消息（游标分页 afterSeq/limit；V5 植入点：vuln 版无归属校验） */
    @GetMapping("/history")
    public Result<Map<String, Object>> history(@RequestParam Long sessionId,
                                               @RequestParam(required = false) Long afterSeq,
                                               @RequestParam(required = false) Integer limit) {
        AuthContext.CurrentUser u = cu();
        return Result.ok(sessionService.history(sessionId, afterSeq, limit, u));
    }

    /** 坐席待接入队列 */
    @GetMapping("/agent/queue")
    public Result<List<ChatSession>> queue() {
        return Result.ok(sessionService.queue());
    }

    /** 坐席接单 */
    @PostMapping("/sessions/{id}/assign")
    public Result<ChatSession> assign(@PathVariable Long id) {
        return Result.ok(sessionService.claim(id, cu()));
    }

    @PostMapping("/sessions/{id}/close")
    public Result<ChatSession> close(@PathVariable Long id) {
        return Result.ok(sessionService.close(id, cu()));
    }

    @PostMapping("/sessions/{id}/ticket")
    public Result<Object> toTicket(@PathVariable Long id) {
        return Result.ok(sessionService.toTicket(id, cu()));
    }

    @PostMapping("/sessions/{id}/rate")
    public Result<Map<String, Object>> rate(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Integer score = body.get("score") instanceof Number n ? n.intValue() : null;
        String comment = body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        return Result.ok(sessionService.rate(id, score, comment, cu()));
    }
}
