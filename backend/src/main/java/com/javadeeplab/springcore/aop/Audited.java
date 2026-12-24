package com.javadeeplab.springcore.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * AOP-01 (#108): marks a demo method whose invocations should be counted by the {@code @Around} advice of the
 * self-invocation lab. Kept as a plain runtime annotation so only the lab's fresh child context sees the aspect.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {}
