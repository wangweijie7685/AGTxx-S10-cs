package com.agtxx.app.module.session.service;

import com.agtxx.app.common.BizException;
import com.agtxx.app.module.audit.service.AuditService;
import com.agtxx.app.module.session.entity.ChatParticipant;
import com.agtxx.app.module.session.entity.ChatSession;
import com.agtxx.app.module.session.mapper.GuestTokenMapper;
import com.agtxx.app.module.session.mapper.ParticipantMapper;
import com.agtxx.app.module.session.mapper.SessionMapper;
import com.agtxx.app.security.FixSwitch;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 匿名访客接入（P0-1 / V6）。
 * v1.0-vuln：凭据 = Base64(sessionId:秒级时间戳)，任何人可推算，且校验时只解码不查库；
 * v1.1-fixed：128 位随机 token，库里只存 SHA-256，校验时按哈希查库并绑定会话与有效期。
 */
@Service
public class GuestService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SessionMapper sessionMapper;
    private final ParticipantMapper participantMapper;
    private final GuestTokenMapper guestTokenMapper;
    private final FixSwitch fix;
    private final AuditService auditService;
    private final long ttlMinutes;

    public GuestService(SessionMapper sessionMapper, ParticipantMapper participantMapper,
                        GuestTokenMapper guestTokenMapper, FixSwitch fix, AuditService auditService,
                        @Value("${app.guest-token-ttl-minutes:240}") long ttlMinutes) {
        this.sessionMapper = sessionMapper;
        this.participantMapper = participantMapper;
        this.guestTokenMapper = guestTokenMapper;
        this.fix = fix;
        this.auditService = auditService;
        this.ttlMinutes = ttlMinutes;
    }

    public Map<String, Object> createGuestSession(String guestName, String skillGroup) {
        String name = guestName == null || guestName.isBlank() ? "访客" : guestName.trim();
        if (name.length() > 32) {
            name = name.substring(0, 32);
        }
        String group = skillGroup == null || skillGroup.isBlank() ? "PRE_SALE" : skillGroup.trim().toUpperCase();
        LocalDateTime now = LocalDateTime.now();

        ChatSession s = new ChatSession();
        s.setGuestName(name);
        s.setSkillGroup(group);
        s.setStatus("WAITING");
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        sessionMapper.insert(s);

        ChatParticipant p = new ChatParticipant();
        p.setSessionId(s.getId());
        p.setPartyType("GUEST");
        p.setPartyId(s.getId()); // 匿名访客的 party_id 就用会话 id（一访客一会话）
        p.setJoinedAt(now);
        participantMapper.insert(p);

        String token = issueToken(s.getId());
        // 审计（访客类）：只记会话 id 与昵称，不落 token 明文（S3）
        auditService.log("HTTP", "guest#" + s.getId(), "GUEST_SESSION_CREATE", "/api/guest/sessions", "OK",
                "session=" + s.getId() + " skillGroup=" + group);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", s.getId());
        out.put("token", token);
        out.put("guestName", name);
        out.put("skillGroup", group);
        out.put("status", s.getStatus());
        return out;
    }

    private String issueToken(Long sessionId) {
        LocalDateTime expireAt = LocalDateTime.now().plusMinutes(ttlMinutes);
        if (!fix.on("V6")) {
            // ===== VULN-V6 植入点：可预测凭据 Base64(sessionId:epochSecond)，不绑定访客 =====
            String raw = sessionId + ":" + (System.currentTimeMillis() / 1000);
            String token = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
            guestTokenMapper.insert(sessionId, sha256(token), expireAt);
            return token;
        }
        // ===== FIX-V6：128 位 CSPRNG 随机 token，仅存哈希、绑定会话与有效期 =====
        byte[] buf = new byte[16];
        RANDOM.nextBytes(buf);
        String token = HexFormat.of().formatHex(buf);
        guestTokenMapper.insert(sessionId, sha256(token), expireAt);
        return token;
    }

    /** 由匿名凭据解析出会话 id；fixed 版校验哈希 + 有效期，失败 401 */
    public Long resolveSessionId(String token) {
        if (token == null || token.isBlank()) {
            throw new BizException(401, "访客凭据无效");
        }
        if (!fix.on("V6")) {
            // ===== VULN-V6：只做 Base64 解码，不查库、不比对绑定 =====
            try {
                String raw = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
                return Long.valueOf(raw.split(":")[0]);
            } catch (RuntimeException e) {
                auditService.log("HTTP", "anonymous", "GUEST_TOKEN", "/api/guest/**", "DENY", "访客凭据无法解码");
                throw new BizException(401, "访客凭据无效");
            }
        }
        Long sid = guestTokenMapper.findSessionByHash(sha256(token));
        if (sid == null) {
            auditService.log("HTTP", "anonymous", "GUEST_TOKEN", "/api/guest/**", "DENY", "访客凭据未命中或已过期");
            throw new BizException(401, "访客凭据无效或已过期");
        }
        return sid;
    }

    public String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
