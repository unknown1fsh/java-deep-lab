package com.javadeeplab.identity.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.javadeeplab.identity.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    /** Loads roles and their permissions in one query: avoids N+1 during authentication. */
    @EntityGraph(attributePaths = {"roles", "roles.permissions"})
    Optional<User> findWithAuthoritiesByUsername(String username);

    boolean existsByUsername(String username);
}
