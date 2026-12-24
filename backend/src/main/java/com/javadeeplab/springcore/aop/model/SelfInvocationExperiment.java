package com.javadeeplab.springcore.aop.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the self-invocation trap lab, by URL slug. */
public enum SelfInvocationExperiment {
    /** OBSERVED: a call through the Spring proxy runs the @Audited advice. */
    EXTERNAL_CALL("external-call"),
    /** OBSERVED: this.inner() skips the proxy, so the advice never runs although inner() executes. */
    SELF_INVOCATION("self-invocation"),
    /** OBSERVED: calling inner() through an ObjectProvider self proxy makes the advice run again. */
    SELF_INJECTION_FIX("self-injection-fix"),
    /** OBSERVED: @Transactional(REQUIRES_NEW) on a self-invoked method opens no transaction until called via proxy. */
    TRANSACTIONAL_SELF_INVOCATION("transactional-self-invocation");

    private final String slug;

    SelfInvocationExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static SelfInvocationExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Self-invocation experiment", slug));
    }
}
