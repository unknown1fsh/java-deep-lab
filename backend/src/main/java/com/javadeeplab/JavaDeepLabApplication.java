package com.javadeeplab;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * JAVA DEEP LAB — Interactive Engineering Academy.
 * <p>
 * Layered modular monolith (package-by-feature). See docs/ARCHITECTURE.md.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class JavaDeepLabApplication {

    public static void main(String[] args) {
        SpringApplication.run(JavaDeepLabApplication.class, args);
    }
}
