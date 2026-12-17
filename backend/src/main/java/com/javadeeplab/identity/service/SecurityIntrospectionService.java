package com.javadeeplab.identity.service;

import com.javadeeplab.identity.dto.response.SecurityFilterChainResponse;

public interface SecurityIntrospectionService {

    SecurityFilterChainResponse describeFilterChains();
}
