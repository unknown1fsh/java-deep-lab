package com.javadeeplab.identity.repository;

import java.util.Collection;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;

import com.javadeeplab.identity.entity.Role;

public interface RoleRepository extends JpaRepository<Role, Long> {

    Set<Role> findByCodeIn(Collection<String> codes);
}
