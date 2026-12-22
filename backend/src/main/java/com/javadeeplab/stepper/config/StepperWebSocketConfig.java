package com.javadeeplab.stepper.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.javadeeplab.identity.config.IdentityProperties;
import com.javadeeplab.stepper.controller.LabControlWebSocketHandler;

/**
 * Registers the lab control channel (TE-05) at {@value #PATH}.
 * <p>
 * Plain WebSocket with JSON frames, no STOMP: there is exactly one client per run and no topic to fan out, so a
 * message broker would add a protocol layer without adding anything. The handshake accepts the same origins as CORS
 * (and the page's own origin), which stops other sites from opening the channel in a visitor's browser.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
public class StepperWebSocketConfig implements WebSocketConfigurer {

    public static final String PATH = "/api/v1/lab-control";

    private final LabControlWebSocketHandler handler;
    private final IdentityProperties identityProperties;

    public StepperWebSocketConfig(LabControlWebSocketHandler handler, IdentityProperties identityProperties) {
        this.handler = handler;
        this.identityProperties = identityProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, PATH)
                .setAllowedOrigins(identityProperties.corsAllowedOrigins().toArray(String[]::new));
    }
}
