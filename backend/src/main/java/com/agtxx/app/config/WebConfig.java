package com.agtxx.app.config;

import com.agtxx.app.security.FixSwitch;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

/**
 * v1.0-vuln：附件目录挂在 Web 静态路径 /upload/** 下（V4 植入点之一）；
 * v1.1-fixed：不再对外映射，附件只能走 /api/attachments/{id}/download 鉴权下载。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final FixSwitch fix;
    private final String uploadDir;

    public WebConfig(FixSwitch fix, @Value("${app.upload-dir}") String uploadDir) {
        this.fix = fix;
        this.uploadDir = uploadDir;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if (!fix.on("V4")) {
            String location = Paths.get(uploadDir).toAbsolutePath().normalize().toUri().toString();
            if (!location.endsWith("/")) {
                location = location + "/";
            }
            registry.addResourceHandler("/upload/**").addResourceLocations(location);
        }
    }
}
