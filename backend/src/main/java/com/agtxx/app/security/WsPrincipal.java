package com.agtxx.app.security;

import java.security.Principal;

/** STOMP 连接级身份：CONNECT 时解析 token 写入，后续 SUBSCRIBE/SEND 只认这里，不认消息体 */
public class WsPrincipal implements Principal {

    public enum Kind { USER, GUEST }

    private final String name;
    private final Kind kind;
    private final Long userId;
    private final String username;
    private final String displayName;
    private final String role;
    private final Long guestSessionId;

    private WsPrincipal(String name, Kind kind, Long userId, String username, String displayName, String role, Long guestSessionId) {
        this.name = name;
        this.kind = kind;
        this.userId = userId;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.guestSessionId = guestSessionId;
    }

    public static WsPrincipal user(AuthContext.CurrentUser u) {
        String role = u.roles().isEmpty() ? "USER" : u.roles().iterator().next();
        return new WsPrincipal("U:" + u.userId(), Kind.USER, u.userId(), u.username(), u.username(), role, null);
    }

    public static WsPrincipal guest(Long sessionId) {
        return new WsPrincipal("G:" + sessionId, Kind.GUEST, null, "guest", "访客", "GUEST", sessionId);
    }

    @Override
    public String getName() {
        return name;
    }

    public Kind getKind() {
        return kind;
    }

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRole() {
        return role;
    }

    public Long getGuestSessionId() {
        return guestSessionId;
    }
}
