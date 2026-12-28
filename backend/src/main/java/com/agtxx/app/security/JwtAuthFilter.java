package com.agtxx.app.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import com.agtxx.app.module.audit.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwt;
    private final AuditService auditService;

    public JwtAuthFilter(JwtService jwt, AuditService auditService) {
        this.jwt = jwt;
        this.auditService = auditService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        try {
            if (header != null && header.startsWith("Bearer ")) {
                try {
                    AuthContext.CurrentUser user = jwt.parse(header.substring(7));
                    AuthContext.set(user);
                    List<org.springframework.security.core.GrantedAuthority> authorities = new ArrayList<>();
                    for (String role : user.roles()) {
                        authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role));
                    }
                    var auth = new UsernamePasswordAuthenticationToken(user, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                } catch (RuntimeException invalid) {
                    // 无效/过期 token 按未登录处理，由 Security 的 401 入口统一响应；同时落一条鉴权失败审计
                    auditService.log("HTTP", "anonymous", "AUTH_FAIL", req.getMethod() + " " + req.getRequestURI(),
                            "DENY", "JWT 非法或已过期");
                }
            }
            chain.doFilter(req, res);
        } finally {
            AuthContext.clear();
            SecurityContextHolder.clearContext();
        }
    }
}
