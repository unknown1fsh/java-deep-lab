package com.javadeeplab.identity.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @Schema(example = "manager") @NotBlank @Size(max = 64) String username,

        @Schema(description = "Demo parola README'de") @NotBlank @Size(max = 128) String password) {

    /** Never print the password, not even in logs or traces. */
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=***]";
    }
}
