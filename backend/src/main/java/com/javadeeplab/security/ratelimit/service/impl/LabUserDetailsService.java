package com.javadeeplab.security.ratelimit.service.impl;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

final class LabUserDetailsService implements UserDetailsService {
    static final String USERNAME = "alice";

    private final String encodedPassword;
    private final LoginAttemptGuard guard;

    LabUserDetailsService(String encodedPassword, LoginAttemptGuard guard) {
        this.encodedPassword = encodedPassword;
        this.guard = guard;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        if (!USERNAME.equals(username)) {
            throw new UsernameNotFoundException("Unknown lab user");
        }
        return User.withUsername(USERNAME)
                .password(encodedPassword)
                .roles("USER")
                .accountLocked(guard.isLocked(username))
                .build();
    }
}
