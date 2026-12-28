package com.agtxx.app.config;

import com.agtxx.app.security.AuthChannelInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

import java.nio.charset.StandardCharsets;

/** STOMP over WebSocket：单一 /ws 端点，/topic 广播，/app 入站（P0-2） */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final AuthChannelInterceptor authChannelInterceptor;

    public WebSocketConfig(AuthChannelInterceptor authChannelInterceptor) {
        this.authChannelInterceptor = authChannelInterceptor;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns("*");
        // 拒绝必须可观测：统一转成带错误码的 STOMP ERROR 帧
        registry.setErrorHandler(new StompSubProtocolErrorHandler() {
            @Override
            public Message<byte[]> handleClientMessageProcessingError(Message<byte[]> clientMessage, Throwable ex) {
                String msg = "ERROR";
                Throwable cur = ex;
                while (cur != null) {
                    if (cur.getMessage() != null && !cur.getMessage().isBlank()) {
                        msg = cur.getMessage();
                        break;
                    }
                    cur = cur.getCause();
                }
                StompHeaderAccessor errorAcc = StompHeaderAccessor.create(StompCommand.ERROR);
                errorAcc.setMessage(msg);
                errorAcc.setContentType(new org.springframework.util.MimeType("text", "plain", StandardCharsets.UTF_8));
                if (clientMessage != null) {
                    StompHeaderAccessor clientAcc = StompHeaderAccessor.wrap(clientMessage);
                    if (clientAcc.getReceiptId() != null) {
                        errorAcc.setReceiptId(clientAcc.getReceiptId());
                    }
                }
                errorAcc.setLeaveMutable(true);
                return MessageBuilder.createMessage(msg.getBytes(StandardCharsets.UTF_8), errorAcc.getMessageHeaders());
            }
        });
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // 心跳 30s（S5 / P0-9）：服务端 30s 收不到客户端心跳即断开；客户端同样按 30s 探测服务端
        registry.enableSimpleBroker("/topic")
                .setHeartbeatValue(new long[]{30000L, 30000L})
                .setTaskScheduler(heartbeatScheduler());
        registry.setApplicationDestinationPrefixes("/app");
    }

    /** 简单代理的心跳检测需要独立的 TaskScheduler；单实例演示用，不依赖外部 MQ */
    @Bean
    public TaskScheduler heartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        scheduler.initialize();
        return scheduler;
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authChannelInterceptor);
    }
}
