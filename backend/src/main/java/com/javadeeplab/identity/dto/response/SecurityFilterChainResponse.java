package com.javadeeplab.identity.dto.response;

import java.util.List;

/** The filter chains as configured in the running application (read from FilterChainProxy). */
public record SecurityFilterChainResponse(List<Chain> chains) {

    public record Chain(int order, String requestMatcher, List<String> filters) {
    }
}
