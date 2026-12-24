package com.javadeeplab.springcore.aop.service;

import com.javadeeplab.springcore.aop.dto.SelfInvocationResult;
import com.javadeeplab.springcore.aop.model.SelfInvocationExperiment;

/**
 * AOP-01 (#108): runs simple proxy, {@code @Audited} and {@code @Transactional} experiments in a fresh child context
 * so self-invocation skipping Spring AOP advice and transaction interception is observed instead of simulated.
 */
public interface SelfInvocationService {

    SelfInvocationResult run(SelfInvocationExperiment experiment);
}
