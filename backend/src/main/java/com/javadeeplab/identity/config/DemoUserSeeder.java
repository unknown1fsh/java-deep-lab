package com.javadeeplab.identity.config;

import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.javadeeplab.identity.entity.User;
import com.javadeeplab.identity.repository.RoleRepository;
import com.javadeeplab.identity.repository.UserRepository;

/**
 * Creates the synthetic demo users (education profile only). The password hash is computed at runtime, so neither
 * a password nor a hash is committed to Flyway migrations.
 */
@Component
@ConditionalOnProperty(name = "lab.security.demo.enabled", havingValue = "true")
public class DemoUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

    private record DemoUser(String username, String displayName, Set<String> roles, boolean locked) {}

    private static final List<DemoUser> DEMO_USERS = List.of(
            new DemoUser("admin", "Ada Admin", Set.of("ADMIN"), false),
            new DemoUser("manager", "Mert Manager", Set.of("MANAGER"), false),
            new DemoUser("customer", "Cem Customer", Set.of("CUSTOMER"), false),
            new DemoUser("auditor", "Aylin Auditor", Set.of("AUDITOR"), false),
            new DemoUser("locked.user", "Kilitli Kullanıcı", Set.of("CUSTOMER"), true));

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final IdentityProperties properties;

    public DemoUserSeeder(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            IdentityProperties properties) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String password = properties.demo().password();
        if (password == null || password.isBlank()) {
            log.warn("lab.security.demo.password is empty: demo users are not created");
            return;
        }
        int created = 0;
        for (DemoUser demo : DEMO_USERS) {
            if (userRepository.existsByUsername(demo.username())) {
                continue;
            }
            userRepository.save(User.create(
                    demo.username(),
                    demo.username() + "@demo.javadeeplab.local",
                    demo.displayName(),
                    passwordEncoder.encode(password),
                    roleRepository.findByCodeIn(demo.roles()),
                    demo.locked()));
            created++;
        }
        log.info("Demo users ready ({} created)", created);
    }
}
