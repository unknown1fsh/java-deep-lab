package com.javadeeplab.integration.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Issue #5 guard: the {@code local-db} test profile ({@code ./mvnw test -Plocal-db}) can never target the
 * application database, because the test schema is wiped before every run.
 */
class LocalTestDatabaseTest {

    @Test
    void testDatabaseNameDefaultsToApplicationNamePlusSuffix() {
        assertThat(LocalTestDatabase.defaultTestDatabase("javadeeplab")).isEqualTo("javadeeplab_test");
    }

    @Test
    void suffixedNameDifferentFromTheApplicationDatabaseIsAccepted() {
        assertThatCode(() -> LocalTestDatabase.requireTestDatabase("javadeeplab_test", "javadeeplab"))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesTheApplicationDatabaseEvenWhenItLooksLikeATestDatabase() {
        // Unsuffixed application database: refused by the suffix check.
        assertThatThrownBy(() -> LocalTestDatabase.requireTestDatabase("javadeeplab", "javadeeplab"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("_test");
        // A development database that itself ends with _test is refused by the equality check.
        assertThatThrownBy(() -> LocalTestDatabase.requireTestDatabase("demo_test", "demo_test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("application database");
    }

    @Test
    void refusesNamesWithoutTheTestSuffix() {
        assertThatThrownBy(() -> LocalTestDatabase.requireTestDatabase("javadeeplab_copy", "javadeeplab"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("_test");
        // The bare suffix is not a database name either.
        assertThatThrownBy(() -> LocalTestDatabase.requireTestDatabase("_test", "javadeeplab"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'_test'");
    }
}
