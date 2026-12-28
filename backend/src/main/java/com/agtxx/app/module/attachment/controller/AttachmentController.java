package com.agtxx.app.module.attachment.controller;

import com.agtxx.app.common.BizException;
import com.agtxx.app.common.Result;
import com.agtxx.app.module.attachment.entity.Attachment;
import com.agtxx.app.module.attachment.service.AttachmentService;
import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.security.AuthContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import java.util.Map;

@RestController
@RequestMapping("/api/attachments")
public class AttachmentController {

    private final AttachmentService attachmentService;
    private final AuditService auditService;

    public AttachmentController(AttachmentService attachmentService, AuditService auditService) {
        this.attachmentService = attachmentService;
        this.auditService = auditService;
    }

    private AuthContext.CurrentUser cu() {
        AuthContext.CurrentUser u = AuthContext.current();
        if (u == null) {
            throw new BizException(401, "未登录");
        }
        return u;
    }

    @PostMapping
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                              @RequestParam("sessionId") Long sessionId) throws IOException {
        return Result.ok(attachmentService.upload(file, sessionId, cu()));
    }

    /** 鉴权下载：禁止浏览器内联渲染（attachment + nosniff），内容一律按二进制流返回 */
    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id) throws IOException {
        AuthContext.CurrentUser u = cu();
        Attachment a = attachmentService.loadForDownload(id, u);
        auditService.log("HTTP", u.username(), "ATTACH_DOWNLOAD", "/api/attachments/" + id + "/download", "OK",
                "id=" + id + " session=" + a.getSessionId());
        Path p = attachmentService.resolvePath(a);
        if (!Files.exists(p)) {
            throw new BizException(404, "附件文件不存在");
        }
        String encoded = URLEncoder.encode(a.getOriginalName(), StandardCharsets.UTF_8).replace("+", "%20");
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        h.set("Content-Disposition", "attachment; filename=\"" + encoded + "\"");
        h.set("X-Content-Type-Options", "nosniff");
        h.setCacheControl("no-store");
        return new ResponseEntity<>(new FileSystemResource(p), h, HttpStatus.OK);
    }
}
