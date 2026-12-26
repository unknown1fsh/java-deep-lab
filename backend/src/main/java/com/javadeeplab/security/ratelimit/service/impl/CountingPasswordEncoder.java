package com.javadeeplab.security.ratelimit.service.impl;

import org.springframework.security.crypto.password.PasswordEncoder;

final class CountingPasswordEncoder implements PasswordEncoder {
    private final PasswordEncoder delegate;
    private int matchesCalls;

    CountingPasswordEncoder(PasswordEncoder delegate) {
        this.delegate = delegate;
    }

    @Override
    public String encode(CharSequence rawPassword) {
        return delegate.encode(rawPassword);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        matchesCalls++;
        return delegate.matches(rawPassword, encodedPassword);
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    int matchesCalls() {
        return matchesCalls;
    }
}
