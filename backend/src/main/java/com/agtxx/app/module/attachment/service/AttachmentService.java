package com.agtxx.app.module.attachment.service;

import com.agtxx.app.common.BizException;
import com.agtxx.app.module.attachment.entity.Attachment;
import com.agtxx.app.module.attachment.mapper.AttachmentMapper;
import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.service.SessionService;
import com.agtxx.app.security.AuthContext;
import com.agtxx.app.security.FixSwitch;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 附件上传与下载（P0-6 / V4）。
 * v1.0-vuln：不校验类型与大小，按原文件名落到 Web 静态目录（/upload/** 可直链访问）；
 * v1.1-fixed：白名单 + 魔数嗅探 + 10MB 上限 + UUID 文件名 + 目录不对外映射 + 鉴权下载。
 * 登录用户与匿名访客走同一套 store()，上传/下载成功与拒绝均落审计（ATTACH_UPLOAD / ATTACH_DOWNLOAD）。
 */
@Service
public class AttachmentService {

    private static final Set<String> ALLOWED_EXT = Set.of("png", "jpg", "jpeg", "pdf", "zip");
    private static final long MAX_SIZE = 10L * 1024 * 1024;

    private final AttachmentMapper attachmentMapper;
    private final SessionService sessionService;
    private final FixSwitch fix;
    private final AuditService auditService;
    private final String uploadDir;

    public AttachmentService(AttachmentMapper attachmentMapper, SessionService sessionService, FixSwitch fix,
                             AuditService auditService, @Value("${app.upload-dir}") String uploadDir) {
        this.attachmentMapper = attachmentMapper;
        this.sessionService = sessionService;
        this.fix = fix;
        this.auditService = auditService;
        this.uploadDir = uploadDir;
    }

    /** 登录用户上传：必须是该会话参与者 */
    public Map<String, Object> upload(MultipartFile file, Long sessionId, AuthContext.CurrentUser u) throws IOException {
        ChatSession s = sessionService.get(sessionId);
        if (!sessionService.canAccess(s, u)) {
            auditService.log("HTTP", u == null ? "anonymous" : u.username(), "ATTACH_UPLOAD",
                    "/api/attachments", "DENY", "非会话参与者 session=" + sessionId);
            throw new BizException(403, "无权向该会话上传附件");
        }
        return store(file, sessionId, SessionService.roleOf(u), u.userId(), u.username());
    }

    /** 匿名访客上传：会话必须是无主访客会话，且 sessionId 与访客 token 绑定的会话一致 */
    public Map<String, Object> uploadAsGuest(MultipartFile file, Long sessionId) throws IOException {
        ChatSession s = sessionService.get(sessionId);
        if (s.getCustomerId() != null) {
            auditService.log("HTTP", "guest#" + sessionId, "ATTACH_UPLOAD", "/api/guest/attachments", "DENY",
                    "目标会话不是访客会话 session=" + sessionId);
            throw new BizException(403, "无权向该会话上传附件");
        }
        return store(file, sessionId, "GUEST", sessionId, "guest#" + sessionId);
    }

    private Map<String, Object> store(MultipartFile file, Long sessionId, String uploaderType, Long uploaderId,
                                      String actor) throws IOException {
        String path = "/api/attachments";
        if (file == null || file.isEmpty()) {
            auditService.log("HTTP", actor, "ATTACH_UPLOAD", path, "DENY", "空文件");
            throw new BizException(400, "文件为空");
        }
        LocalDateTime now = LocalDateTime.now();
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Files.createDirectories(dir);

        Attachment a = new Attachment();
        a.setSessionId(sessionId);
        a.setUploaderType(uploaderType);
        a.setUploaderId(uploaderId);
        a.setOriginalName(file.getOriginalFilename() == null ? "file" : file.getOriginalFilename());
        a.setSizeBytes(file.getSize());
        a.setCreatedAt(now);

        if (!fix.on("V4")) {
            // ===== VULN-V4 植入点：无类型/内容校验，原文件名直接写入 Web 静态目录 =====
            String name = a.getOriginalName();
            Path target = dir.resolve(name);
            file.transferTo(target.toFile());
            a.setStoredPath(target.toString());
            a.setPublicUrl("/upload/" + name);
            a.setContentType(file.getContentType() == null ? "application/octet-stream" : file.getContentType());
            attachmentMapper.insert(a);
        } else {
            // ===== FIX-V4：扩展名白名单 + 魔数嗅探 + 大小上限 + 随机文件名 =====
            String original = a.getOriginalName();
            String ext = "";
            int dot = original.lastIndexOf('.');
            if (dot >= 0) {
                ext = original.substring(dot + 1).toLowerCase(Locale.ROOT);
            }
            if (!ALLOWED_EXT.contains(ext)) {
                auditService.log("HTTP", actor, "ATTACH_UPLOAD", path, "DENY",
                        "扩展名不在白名单 ext=" + (ext.isEmpty() ? "(none)" : ext));
                throw new BizException(415, "不支持的附件类型：" + (ext.isEmpty() ? "(无扩展名)" : ext));
            }
            if (file.getSize() > MAX_SIZE) {
                auditService.log("HTTP", actor, "ATTACH_UPLOAD", path, "DENY", "超过 10MB size=" + file.getSize());
                throw new BizException(413, "附件超过 10MB 上限");
            }
            byte[] head = new byte[8];
            try (var in = file.getInputStream()) {
                int n = in.read(head);
                if (n < 4 || !magicMatches(head, n, ext)) {
                    auditService.log("HTTP", actor, "ATTACH_UPLOAD", path, "DENY", "魔数与扩展名不符 ext=" + ext);
                    throw new BizException(415, "文件内容与扩展名不匹配");
                }
            }
            String storedName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            Path target = dir.resolve(storedName);
            file.transferTo(target.toFile());
            a.setStoredPath(target.toString());
            a.setPublicUrl(null); // 不提供直链，只能走鉴权下载
            a.setContentType(switch (ext) {
                case "png" -> "image/png";
                case "jpg", "jpeg" -> "image/jpeg";
                case "pdf" -> "application/pdf";
                case "zip" -> "application/zip";
                default -> "application/octet-stream";
            });
            attachmentMapper.insert(a);
        }

        auditService.log("HTTP", actor, "ATTACH_UPLOAD", path, "OK",
                "id=" + a.getId() + " session=" + sessionId + " name=" + a.getOriginalName() + " size=" + a.getSizeBytes());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", a.getId());
        out.put("originalName", a.getOriginalName());
        out.put("sizeBytes", a.getSizeBytes());
        out.put("publicUrl", a.getPublicUrl());
        out.put("downloadUrl", "/api/attachments/" + a.getId() + "/download");
        return out;
    }

    /** 下载：必须是该会话参与者；固定版（以及 vuln 版的下载接口）都强制鉴权 + nosniff + attachment */
    public Attachment loadForDownload(Long id, AuthContext.CurrentUser u) {
        Attachment a = attachmentMapper.selectById(id);
        if (a == null) {
            throw new BizException(404, "附件不存在");
        }
        ChatSession s = sessionService.get(a.getSessionId());
        if (!sessionService.canAccess(s, u)) {
            auditService.log("HTTP", u == null ? "anonymous" : u.username(), "ATTACH_DOWNLOAD",
                    "/api/attachments/" + id + "/download", "DENY", "非会话参与者 session=" + a.getSessionId());
            throw new BizException(403, "无权下载该附件");
        }
        return a;
    }

    /** 访客下载：附件必须属于访客自己的会话 */
    public Attachment loadForGuest(Long id, Long guestSessionId) {
        Attachment a = attachmentMapper.selectById(id);
        if (a == null) {
            throw new BizException(404, "附件不存在");
        }
        ChatSession s = sessionService.get(a.getSessionId());
        if (s.getCustomerId() != null || guestSessionId == null || !guestSessionId.equals(s.getId())) {
            auditService.log("HTTP", "guest#" + guestSessionId, "ATTACH_DOWNLOAD",
                    "/api/guest/attachments/" + id, "DENY", "附件不属于当前访客会话");
            throw new BizException(403, "无权下载该附件");
        }
        return a;
    }

    /** 附件落盘路径：种子附件（stored_path 以 @seed/ 开头）解析到 <upload-dir>/seed/ 下，其余按原路径 */
    public java.nio.file.Path resolvePath(Attachment a) {
        String stored = a.getStoredPath();
        if (stored != null && stored.startsWith("@seed/")) {
            return Paths.get(uploadDir).toAbsolutePath().normalize().resolve("seed").resolve(stored.substring(6));
        }
        return Paths.get(stored);
    }

    private boolean magicMatches(byte[] h, int n, String ext) {
        return switch (ext) {
            case "png" -> n >= 4 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
            case "jpg", "jpeg" -> n >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
            case "pdf" -> n >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F';
            case "zip" -> n >= 4 && h[0] == 'P' && h[1] == 'K' && (h[2] == 3 || h[2] == 5 || h[2] == 7);
            default -> false;
        };
    }
}
