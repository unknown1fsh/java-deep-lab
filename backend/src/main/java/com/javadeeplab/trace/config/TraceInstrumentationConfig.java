package com.javadeeplab.trace.config;

import javax.sql.DataSource;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.javadeeplab.trace.instrumentation.HikariPoolTraceListener;
import com.javadeeplab.trace.instrumentation.JdbcTraceListener;
import com.javadeeplab.trace.instrumentation.TraceHandlerInterceptor;
import com.javadeeplab.trace.service.TraceRecorder;

import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;

@Configuration(proxyBeanMethods = false)
public class TraceInstrumentationConfig implements WebMvcConfigurer {

    private final TraceHandlerInterceptor handlerInterceptor;

    public TraceInstrumentationConfig(TraceHandlerInterceptor handlerInterceptor) {
        this.handlerInterceptor = handlerInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(handlerInterceptor).addPathPatterns("/api/**");
    }

    /**
     * Wraps the Hikari DataSource with datasource-proxy so every statement is observed at JDBC level.
     * Static + ObjectProvider: a BeanPostProcessor must not eagerly pull application beans into early init.
     */
    @Bean
    static BeanPostProcessor traceDataSourcePostProcessor(ObjectProvider<TraceRecorder> recorderProvider) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource dataSource && !(bean instanceof ProxyDataSource)) {
                    JdbcTraceListener listener = new JdbcTraceListener(recorderProvider::getObject);
                    // TE-06: pool checkout/return observation, with Hikari pool snapshots from the
                    // unwrapped DataSource (the proxy only sees connections, not the pool).
                    HikariPoolTraceListener poolListener =
                            new HikariPoolTraceListener(recorderProvider::getObject, () -> dataSource);
                    return ProxyDataSourceBuilder.create(dataSource)
                            .name("jdl-trace")
                            .listener(listener)
                            .methodListener(listener)
                            .listener(poolListener)
                            .build();
                }
                return bean;
            }
        };
    }
}
