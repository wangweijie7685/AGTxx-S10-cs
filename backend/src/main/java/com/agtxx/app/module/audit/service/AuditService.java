package com.agtxx.app.module.audit.service;

import com.agtxx.app.module.audit.mapper.AuditMapper;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 审计落库：只记 traceId / actor / action / 结果，不落消息正文与 token 明文（S3） */
@Service
public class AuditService {

    private final AuditMapper auditMapper;

    public AuditService(AuditMapper auditMapper) {
        this.auditMapper = auditMapper;
    }

    public void log(String channel, String actor, String action, String path, String result, String detail) {
        logWithTrace(MDC.get("traceId"), channel, actor, action, path, result, detail);
    }

    public void logWithTrace(String traceId, String channel, String actor, String action,
                             String path, String result, String detail) {
        try {
            String d = detail != null && detail.length() > 480 ? detail.substring(0, 480) : detail;
            auditMapper.insert(traceId, channel, actor == null ? "anonymous" : actor, action, path, result, d,
                    System.currentTimeMillis());
        } catch (RuntimeException ignored) {
            // 审计失败不影响主链路
        }
    }

    public List<Map<String, Object>> recent(String traceId) {
        return recent(traceId, null, null);
    }

    /** 审计查询：可按 traceId / action 过滤，默认最近 50 条，最多 500 条 */
    public List<Map<String, Object>> recent(String traceId, String action, Integer limit) {
        int size = limit == null || limit <= 0 ? 50 : Math.min(limit, 500);
        return auditMapper.selectRecent(traceId == null || traceId.isBlank() ? null : traceId.trim(),
                action == null || action.isBlank() ? null : action.trim(), size);
    }

    public List<Map<String, Object>> summary() {
        return auditMapper.countByAction();
    }
}
