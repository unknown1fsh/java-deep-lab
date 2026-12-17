package com.javadeeplab.identity.service;

import com.javadeeplab.identity.dto.request.LoginRequest;
import com.javadeeplab.identity.dto.response.TokenResponse;

public interface AuthService {

    TokenResponse login(LoginRequest request);

    /** Issues a token for a configured demo user. Only available when demo mode is enabled. */
    TokenResponse demoLogin(String username);
}
