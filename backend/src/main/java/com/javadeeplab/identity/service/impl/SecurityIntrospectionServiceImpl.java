package com.javadeeplab.identity.service.impl;

import java.util.ArrayList;
import java.util.List;

import org.springframework.security.web.DefaultSecurityFilterChain;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.stereotype.Service;

import com.javadeeplab.identity.dto.response.SecurityFilterChainResponse;
import com.javadeeplab.identity.service.SecurityIntrospectionService;

/** Reads the REAL configured filter chains from the FilterChainProxy bean — nothing is hard-coded. */
@Service
public class SecurityIntrospectionServiceImpl implements SecurityIntrospectionService {

    private final FilterChainProxy filterChainProxy;

    public SecurityIntrospectionServiceImpl(FilterChainProxy filterChainProxy) {
        this.filterChainProxy = filterChainProxy;
    }

    @Override
    public SecurityFilterChainResponse describeFilterChains() {
        List<SecurityFilterChainResponse.Chain> chains = new ArrayList<>();
        List<SecurityFilterChain> configured = filterChainProxy.getFilterChains();
        for (int i = 0; i < configured.size(); i++) {
            SecurityFilterChain chain = configured.get(i);
            String matcher = chain instanceof DefaultSecurityFilterChain defaultChain
                    ? defaultChain.getRequestMatcher().toString()
                    : chain.getClass().getSimpleName();
            List<String> filters = chain.getFilters().stream()
                    .map(f -> f.getClass().getSimpleName())
                    .toList();
            chains.add(new SecurityFilterChainResponse.Chain(i, matcher, filters));
        }
        return new SecurityFilterChainResponse(chains);
    }
}
