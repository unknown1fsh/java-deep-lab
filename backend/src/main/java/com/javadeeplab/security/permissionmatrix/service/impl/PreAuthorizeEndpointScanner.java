package com.javadeeplab.security.permissionmatrix.service.impl;

import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Reads the real {@code @PreAuthorize} rules from the application's handler mappings. The rule is looked up on the
 * handler method first and on its controller class second, like Spring Security does. Handler methods are never
 * invoked.
 */
final class PreAuthorizeEndpointScanner {
    private static final String APP_PACKAGE = "com.javadeeplab.";

    private final RequestMappingHandlerMapping handlerMapping;

    PreAuthorizeEndpointScanner(RequestMappingHandlerMapping handlerMapping) {
        this.handlerMapping = handlerMapping;
    }

    List<ProtectedEndpoint> scan() {
        Map<String, ProtectedEndpoint> byColumn = new TreeMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry :
                handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handlerMethod = entry.getValue();
            if (!handlerMethod.getBeanType().getName().startsWith(APP_PACKAGE)) {
                continue;
            }
            Method method = handlerMethod.getMethod();
            PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
            if (rule == null) {
                rule = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), PreAuthorize.class);
            }
            if (rule == null) {
                continue;
            }
            RequestMappingInfo mapping = entry.getKey();
            Set<RequestMethod> httpMethods = mapping.getMethodsCondition().getMethods();
            if (httpMethods.isEmpty()) {
                httpMethods = EnumSet.allOf(RequestMethod.class);
            }
            Object target = handlerMethod.createWithResolvedBean().getBean();
            for (String pattern : mapping.getPatternValues()) {
                for (RequestMethod httpMethod : httpMethods) {
                    String column = httpMethod.name() + " " + pattern;
                    byColumn.putIfAbsent(column, new ProtectedEndpoint(column, rule.value(), target, method));
                }
            }
        }
        return List.copyOf(byColumn.values());
    }

    record ProtectedEndpoint(String column, String expression, Object target, Method method) {}
}
