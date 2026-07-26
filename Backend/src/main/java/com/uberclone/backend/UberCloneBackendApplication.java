package com.uberclone.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.uberclone.backend.ratelimit.RateLimiterProperties;

@EnableScheduling
@EnableConfigurationProperties(RateLimiterProperties.class)
@SpringBootApplication(exclude = {UserDetailsServiceAutoConfiguration.class})
public class UberCloneBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(UberCloneBackendApplication.class, args);
    }
}
