package com.javadeeplab.trace.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;

import com.javadeeplab.trace.context.TracePropagatingTaskDecorator;

/**
 * Enables {@code @Async} and binds trace context propagation to Spring Boot's auto-configured
 * {@code applicationTaskExecutor} (TE-03).
 * <p>
 * Spring Boot applies every {@link TaskDecorator} bean to its auto-configured executor — the platform-thread pool
 * <i>and</i> the virtual-thread variant enabled by {@code spring.threads.virtual.enabled} — so no executor is
 * defined here. Propagation therefore follows whatever executor model the application runs with.
 * <p>
 * Do <b>not</b> enable {@code spring.task.execution.propagate-context}: that would register Boot's own
 * micrometer-based decorator next to ours and leave two {@link TaskDecorator} candidates in the context.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
public class AsyncConfig {

    @Bean
    public TaskDecorator tracePropagatingTaskDecorator() {
        return new TracePropagatingTaskDecorator();
    }
}
