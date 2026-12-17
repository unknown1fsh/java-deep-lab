package com.javadeeplab.identity.dto.response;

import java.util.List;

public record CurrentUserResponse(String username, List<String> roles, List<String> permissions) {
}
