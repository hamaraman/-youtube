package com.example.demo.config;

import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.boot.tomcat.TomcatConnectorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    // CORS는 SecurityConfig#corsConfigurationSource()에서 한 곳에서 통합 관리한다.
    // (allowedHeaders 축소, allowedOrigins 환경변수 주입 포함)

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String uploadPath = new File("uploads").getAbsolutePath() + File.separator;

        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:" + uploadPath);
    }

    @Bean
    public TomcatConnectorCustomizer uploadTimeoutCustomizer() {
        return connector -> {
            if (connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> proto) {
                proto.setDisableUploadTimeout(false);
                proto.setConnectionUploadTimeout(3_600_000);
            }
        };
    }
}