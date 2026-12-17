package com.javadeeplab.identity.entity;

import java.util.HashSet;
import java.util.Set;

import com.javadeeplab.shared.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Application user. Table is {@code app_user} because {@code user} is a reserved word in PostgreSQL.
 * The password is stored only as a DelegatingPasswordEncoder hash ({bcrypt}...).
 */
@Getter
@Entity
@Table(name = "app_user")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    @Column(nullable = false, unique = true, length = 64)
    private String username;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private boolean locked;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "user_role",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    public static User create(String username, String email, String displayName, String passwordHash,
                              Set<Role> roles, boolean locked) {
        User user = new User();
        user.username = username;
        user.email = email;
        user.displayName = displayName;
        user.passwordHash = passwordHash;
        user.roles = new HashSet<>(roles);
        user.locked = locked;
        return user;
    }
}
