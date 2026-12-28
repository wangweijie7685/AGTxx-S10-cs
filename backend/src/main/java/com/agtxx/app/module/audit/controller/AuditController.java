package com.agtxx.app.module.audit.controller;

import com.agtxx.app.common.Result;
import com.agtxx.app.module.audit.service.AuditService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    /** 按 traceId 串联一条消息：HTTP 接入 → STOMP 发送 → 落库 → 广播（P0-10）；可按 action 过滤 */
    @GetMapping
    public Result<List<Map<String, Object>>> recent(@RequestParam(required = false) String traceId,
                                                    @RequestParam(required = false) String action,
                                                    @RequestParam(required = false) Integer limit) {
        return Result.ok(auditService.recent(traceId, action, limit));
    }

    /** 审计按动作汇总（登录/访客/附件/鉴权失败/消息/工单…各自条数），供主管看板与基线自检 */
    @GetMapping("/summary")
    public Result<List<Map<String, Object>>> summary() {
        return Result.ok(auditService.summary());
    }
}
