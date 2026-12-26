package com.javadeeplab.security.permissionmatrix.service.impl;

import java.lang.reflect.Method;

import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.security.access.expression.ExpressionUtils;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.core.Authentication;
import org.springframework.security.util.SimpleMethodInvocation;

/**
 * Evaluates {@code @PreAuthorize} SpEL expressions with Spring Security's real method security expression handler.
 * Only the expression is evaluated; the controller method is never called.
 */
final class PreAuthorizeEvaluator {
    private final DefaultMethodSecurityExpressionHandler handler = new DefaultMethodSecurityExpressionHandler();
    private final SpelExpressionParser parser = new SpelExpressionParser();

    boolean grants(String expression, Authentication authentication, Object target, Method method) {
        var parsed = parser.parseExpression(expression);
        var invocation = new SimpleMethodInvocation(target, method);
        var context = handler.createEvaluationContext(() -> authentication, invocation);
        return ExpressionUtils.evaluateAsBoolean(parsed, context);
    }
}
