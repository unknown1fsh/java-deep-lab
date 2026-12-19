package com.javadeeplab.identity.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.identity.dto.request.DemoLoginRequest;
import com.javadeeplab.identity.dto.request.LoginRequest;
import com.javadeeplab.identity.dto.response.CurrentUserResponse;
import com.javadeeplab.identity.dto.response.TokenResponse;
import com.javadeeplab.identity.security.JwtConfig;
import com.javadeeplab.identity.service.AuthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "JWT login ve oturum bilgisi")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "Kullanıcı adı/parola ile JWT access token al")
    @SecurityRequirements
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @Operation(
            summary = "Demo persona olarak token al (sadece education profili)",
            description = "Lab arayüzü parolayla uğraşmadan admin/manager/customer rollerine geçebilsin diye vardır. "
                    + "prod profilinde kapalıdır.")
    @SecurityRequirements
    @PostMapping("/demo-login")
    public TokenResponse demoLogin(@Valid @RequestBody DemoLoginRequest request) {
        return authService.demoLogin(request.username());
    }

    @Operation(summary = "Token'daki kimlik ve yetkiler")
    @GetMapping("/me")
    public CurrentUserResponse me(@AuthenticationPrincipal Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList(JwtConfig.ROLES_CLAIM);
        List<String> permissions = jwt.getClaimAsStringList(JwtConfig.PERMISSIONS_CLAIM);
        return new CurrentUserResponse(
                jwt.getSubject(), roles == null ? List.of() : roles, permissions == null ? List.of() : permissions);
    }
}
