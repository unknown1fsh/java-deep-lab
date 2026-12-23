package com.javadeeplab.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpaWebConfigTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "labs/product-crud", "modules/jpa", "labs/product-crud/"})
    void clientRoutesFallBackToIndex(String path) {
        assertThat(SpaWebConfig.isClientRoute(path)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "api/v1/unknown",
                "actuator/env",
                "v3/api-docs",
                "swagger-ui/index.html",
                "error",
                "missing.js",
                "assets/app-deadbeef.css",
                "robots.txt"
            })
    void backendPathsAndFilesNeverFallBack(String path) {
        assertThat(SpaWebConfig.isClientRoute(path)).isFalse();
    }
}
