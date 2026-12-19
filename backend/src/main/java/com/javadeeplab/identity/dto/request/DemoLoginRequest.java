package com.javadeeplab.identity.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Education-profile only: lets the lab UI act as a demo persona without handling passwords. */
public record DemoLoginRequest(
        @Schema(example = "admin") @NotBlank String username) {}
