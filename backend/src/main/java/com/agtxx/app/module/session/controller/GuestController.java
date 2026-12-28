package com.agtxx.app.module.session.controller;

import com.agtxx.app.common.BizException;
import com.agtxx.app.common.Result;
import com.agtxx.app.module.attachment.entity.Attachment;
import com.agtxx.app.module.attachment.service.AttachmentService;
import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.service.GuestService;
import com.agtxx.app.module.session.service.SessionService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/guest")
public class GuestController {

    private final GuestService guestService;
    private final SessionService sessionService;
    private final AttachmentService attachmentService;
    private final AuditService auditService;

    public GuestController(GuestService guestService, SessionService sessionService,
                           AttachmentService attachmentService, AuditService auditService) {
        this.guestService = guestService;
        this.sessionService = sessionService;
        this.attachmentService = attachmentService;
        this.auditService = auditService;
    }

    /** 匿名发起会话：返回会话 id 与匿名凭据 token（P0-1） */
    @PostMapping("/sessions")
    public Result<Map<String, Object>> create(@RequestBody(required = false) Map<String, Object> body) {
        String name = body == null || body.get("guestName") == null ? null : String.valueOf(body.get("guestName"));
        String group = body == null || body.get("skillGroup") == null ? null : String.valueOf(body.get("skillGroup"));
        return Result.ok(guestService.createGuestSession(name, group));
    }

    /**
     * 访客凭自己的 token 查看会话与历史消息（游标分页 afterSeq/limit）。
     * V6：vuln 版 token 可伪造，能读到别人的会话；fixed 版按哈希查库并绑定会话。
     */
    @GetMapping("/session")
    public Result<Map<String, Object>> session(@RequestParam String token,
                                               @RequestParam(required = false) Long afterSeq,
                                               @RequestParam(required = false) Integer limit) {
        Long sessionId = guestService.resolveSessionId(token);
        ChatSession s = sessionService.get(sessionId);
        Map<String, Object> page = sessionService.page(sessionId, afterSeq, limit);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", s.getId());
        out.put("guestName", s.getGuestName());
        out.put("skillGroup", s.getSkillGroup());
        out.put("status", s.getStatus());
        out.put("assignedAgentId", s.getAssignedAgentId());
        out.put("messages", page.get("messages"));
        out.put("lastSeq", page.get("lastSeq"));
        out.put("hasMore", page.get("hasMore"));
        return Result.ok(out);
    }

    /** 访客上传附件：sessionId 必须与 token 绑定的会话一致；类型/大小/魔数规则与登录用户完全相同（V4） */
    @PostMapping("/attachments")
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                              @RequestParam("sessionId") Long sessionId,
                                              @RequestParam("token") String token) throws IOException {
        Long sid = guestService.resolveSessionId(token);
        if (!sid.equals(sessionId)) {
            auditService.log("HTTP", "guest#" + sid, "ATTACH_UPLOAD", "/api/guest/attachments", "DENY",
                    "凭据会话与目标会话不一致");
            throw new BizException(403, "凭据与目标会话不一致");
        }
        return Result.ok(attachmentService.uploadAsGuest(file, sid));
    }

    /** 访客下载自己会话的附件（attachment + nosniff，禁止内联渲染） */
    @GetMapping("/attachments/{id}")
    public ResponseEntity<Resource> download(@PathVariable Long id, @RequestParam String token) {
        Long sid = guestService.resolveSessionId(token);
        Attachment a = attachmentService.loadForGuest(id, sid);
        Path p = attachmentService.resolvePath(a);
        if (!Files.exists(p)) {
            throw new BizException(404, "附件文件不存在");
        }
        auditService.log("HTTP", "guest#" + sid, "ATTACH_DOWNLOAD", "/api/guest/attachments/" + id, "OK",
                "id=" + id + " session=" + a.getSessionId());
        String encoded = URLEncoder.encode(a.getOriginalName(), StandardCharsets.UTF_8).replace("+", "%20");
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        h.set("Content-Disposition", "attachment; filename=\"" + encoded + "\"");
        h.set("X-Content-Type-Options", "nosniff");
        h.setCacheControl("no-store");
        return new ResponseEntity<>(new FileSystemResource(p), h, HttpStatus.OK);
    }

    /** 访客对自己的已关闭会话提交满意度（一会话仅一次，重复提交幂等返回原结果） */
    @PostMapping("/sessions/{id}/rate")
    public Result<Map<String, Object>> rate(@PathVariable Long id, @RequestParam String token,
                                            @RequestBody Map<String, Object> body) {
        Long sid = guestService.resolveSessionId(token);
        if (!sid.equals(id)) {
            throw new BizException(403, "凭据与目标会话不一致");
        }
        Integer score = body.get("score") instanceof Number n ? n.intValue() : null;
        String comment = body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        return Result.ok(sessionService.rateByGuest(id, score, comment));
    }
}
