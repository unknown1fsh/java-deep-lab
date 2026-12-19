package com.javadeeplab.identity.service.impl;

import java.util.Set;
import java.util.TreeSet;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.javadeeplab.identity.entity.User;
import com.javadeeplab.identity.repository.UserRepository;

/**
 * Loads a user with roles and permissions in a single query (EntityGraph) and flattens them to authorities:
 * {@code ROLE_MANAGER}, {@code PRODUCT_CREATE}, ...
 */
@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public DatabaseUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        User user = userRepository
                .findWithAuthoritiesByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Bad credentials"));
        Set<String> authorities = new TreeSet<>();
        user.getRoles().forEach(role -> {
            authorities.add("ROLE_" + role.getCode());
            role.getPermissions().forEach(permission -> authorities.add(permission.getCode()));
        });
        return org.springframework.security.core.userdetails.User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .disabled(!user.isEnabled())
                .accountLocked(user.isLocked())
                .authorities(
                        authorities.stream().map(SimpleGrantedAuthority::new).toList())
                .build();
    }
}
