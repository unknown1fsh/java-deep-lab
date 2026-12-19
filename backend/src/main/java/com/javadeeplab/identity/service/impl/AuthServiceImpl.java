package com.javadeeplab.identity.service.impl;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.javadeeplab.identity.config.IdentityProperties;
import com.javadeeplab.identity.dto.request.LoginRequest;
import com.javadeeplab.identity.dto.response.TokenResponse;
import com.javadeeplab.identity.security.JwtConfig;
import com.javadeeplab.identity.service.AuthService;

@Service
public class AuthServiceImpl implements AuthService {

    private static final String ROLE_PREFIX = "ROLE_";

    private final AuthenticationManager authenticationManager;
    private final UserDetailsService userDetailsService;
    private final JwtEncoder jwtEncoder;
    private final IdentityProperties properties;

    public AuthServiceImpl(
            AuthenticationManager authenticationManager,
            UserDetailsService userDetailsService,
            JwtEncoder jwtEncoder,
            IdentityProperties properties) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
    }

    @Override
    public TokenResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        return issue(authentication.getName(), authentication.getAuthorities());
    }

    @Override
    public TokenResponse demoLogin(String username) {
        IdentityProperties.Demo demo = properties.demo();
        if (!demo.enabled() || !demo.usernames().contains(username)) {
            throw new BadCredentialsException("Demo login is not available for this user");
        }
        UserDetails user = userDetailsService.loadUserByUsername(username);
        if (!user.isAccountNonLocked() || !user.isEnabled()) {
            throw new org.springframework.security.authentication.LockedException("Account unavailable");
        }
        return issue(user.getUsername(), user.getAuthorities());
    }

    private TokenResponse issue(String username, Collection<? extends GrantedAuthority> authorities) {
        List<String> roles = authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(ROLE_PREFIX))
                .map(a -> a.substring(ROLE_PREFIX.length()))
                .sorted()
                .toList();
        List<String> permissions = authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> !a.startsWith(ROLE_PREFIX))
                .sorted()
                .toList();
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(username)
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim(JwtConfig.ROLES_CLAIM, roles)
                .claim(JwtConfig.PERMISSIONS_CLAIM, permissions)
                .build();
        String token = jwtEncoder
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new TokenResponse(
                token, "Bearer", properties.accessTokenTtl().toSeconds(), username, roles, permissions);
    }
}
