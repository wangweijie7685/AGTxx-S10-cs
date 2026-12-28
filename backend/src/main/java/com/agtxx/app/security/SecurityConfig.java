package com.agtxx.app.security;

import com.agtxx.app.module.audit.service.AuditService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** 前端静态资源（访客端 index.html / 坐席端 agent.html / 打包产物 assets）——只放行静态页本身，API 一律走鉴权 */
    private static final AntPathRequestMatcher[] STATIC_WHITELIST = {
            new AntPathRequestMatcher("/"),
            new AntPathRequestMatcher("/index.html"),
            new AntPathRequestMatcher("/agent.html"),
            new AntPathRequestMatcher("/favicon.ico"),
            new AntPathRequestMatcher("/assets/**")
    };

    @Bean
    public SecurityFilterChain chain(HttpSecurity http, JwtAuthFilter jwtFilter, AuditService auditService) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(STATIC_WHITELIST).permitAll()
                        .requestMatchers("/api/auth/login", "/actuator/health", "/api/meta").permitAll()
                        .requestMatchers("/api/guest/**").permitAll()
                        // /ws 握手放行，身份在 STOMP CONNECT 帧校验；/upload/** 仅 vuln 版存在映射（V4）
                        .requestMatchers("/ws", "/ws/**", "/upload/**").permitAll()
                        .requestMatchers("/api/agent/**").hasAnyRole("AGENT", "SUPERVISOR")
                        .requestMatchers("/api/supervisor/**").hasAnyRole("SUPERVISOR", "ADMIN")
                        .requestMatchers("/api/audit/**").hasAnyRole("SUPERVISOR", "ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> {
                    e.authenticationEntryPoint((req, res, ex) -> {
                        // 审计（鉴权失败类）：未登录 / 凭据无效访问受保护接口
                        auditService.log("HTTP", "anonymous", "AUTH_FAIL", req.getMethod() + " " + req.getRequestURI(),
                                "DENY", "401 未登录或凭据无效");
                        res.setStatus(401);
                        res.setContentType("application/json;charset=UTF-8");
                        res.getWriter().write("{\"code\":401,\"message\":\"未登录或凭据无效\",\"data\":null}");
                    });
                    e.accessDeniedHandler((req, res, ex) -> {
                        // 审计（鉴权失败类）：已登录但角色不足（如 CUSTOMER 访问 /api/supervisor/**）
                        String actor = req.getUserPrincipal() == null ? "anonymous" : req.getUserPrincipal().getName();
                        auditService.log("HTTP", actor, "AUTH_FAIL", req.getMethod() + " " + req.getRequestURI(),
                                "DENY", "403 角色权限不足");
                        res.setStatus(403);
                        res.setContentType("application/json;charset=UTF-8");
                        res.getWriter().write("{\"code\":403,\"message\":\"权限不足\",\"data\":null}");
                    });
                })
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
