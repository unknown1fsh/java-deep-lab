package com.javadeeplab.database.specification.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class SpecificationAllowlistTest {

    private final FieldAllowlist allowlist = new FieldAllowlist();

    @Test
    @Timeout(5)
    void allowsTheFourPublicFieldsAndMapsEachToItsEntityPath() {
        assertThat(allowlist.allowedFields()).containsExactly("name", "category", "price", "stock");
        assertThat(allowlist.entityPath("name")).isEqualTo("name");
        assertThat(allowlist.entityPath("category")).isEqualTo("category");
        assertThat(allowlist.entityPath("price")).isEqualTo("price");
        assertThat(allowlist.entityPath("stock")).isEqualTo("stock");
        assertThat(allowlist.allows("name")).isTrue();
        assertThat(allowlist.allows("category")).isTrue();
        assertThat(allowlist.allows("price")).isTrue();
        assertThat(allowlist.allows("stock")).isTrue();
    }

    @Test
    @Timeout(5)
    void rejectsInternalCostWithARejectedFieldException() {
        assertThatThrownBy(() -> allowlist.entityPath("internalCost"))
                .isInstanceOf(RejectedFieldException.class)
                .hasMessageContaining("internalCost")
                .hasMessageContaining("name, category, price, stock")
                .satisfies(exception ->
                        assertThat(((RejectedFieldException) exception).field()).isEqualTo("internalCost"));
        assertThat(allowlist.allows("internalCost")).isFalse();
    }

    @Test
    @Timeout(5)
    void rejectsUnknownAndNullFieldNames() {
        assertThatThrownBy(() -> allowlist.entityPath("internal_cost"))
                .isInstanceOf(RejectedFieldException.class)
                .hasMessageContaining("internal_cost");
        assertThatThrownBy(() -> allowlist.entityPath("unknown")).isInstanceOf(RejectedFieldException.class);
        assertThatThrownBy(() -> allowlist.entityPath(null))
                .isInstanceOf(RejectedFieldException.class)
                .hasMessageContaining("null");
        assertThat(allowlist.allows(null)).isFalse();
        assertThat(allowlist.allows("unknown")).isFalse();
    }
}
