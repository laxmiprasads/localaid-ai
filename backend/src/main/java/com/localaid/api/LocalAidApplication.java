package com.localaid.api;

import com.localaid.api.security.JwtProperties;
import com.localaid.api.service.ai.AiServiceProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({JwtProperties.class, AiServiceProperties.class})
public class LocalAidApplication {

    public static void main(String[] args) {
        SpringApplication.run(LocalAidApplication.class, args);
    }
}
