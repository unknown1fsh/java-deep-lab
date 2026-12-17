package com.javadeeplab.identity.dto.response;

import java.util.List;

public record TokenResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        String username,
        List<String> roles,
        List<String> permissions) {

    @Override
    public String toString() {
        return "TokenResponse[username=" + username + ", accessToken=***]";
    }
}
