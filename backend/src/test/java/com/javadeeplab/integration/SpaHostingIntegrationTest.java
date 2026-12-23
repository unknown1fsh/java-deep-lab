package com.javadeeplab.integration;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;

/**
 * The deployed jar serves the built frontend itself (#37). The test classpath carries a stand-in
 * {@code static/index.html} and one hashed asset, as the Docker build copies {@code frontend/dist} there.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"public-demo", "test"})
class SpaHostingIntegrationTest {

    private static final String INDEX_MARKER = "data-test=\"spa-index\"";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void rootForwardsToTheAppShell() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
    }

    @Test
    void appShellIsServedWithoutCachingAndWithTheCsp() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString(INDEX_MARKER)))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")));
    }

    @Test
    void clientRoutesFallBackToTheAppShell() throws Exception {
        mvc.perform(get("/labs/product-crud"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(INDEX_MARKER)));
        mvc.perform(get("/modules/jpa"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(INDEX_MARKER)));
    }

    @Test
    void hashedAssetsAreCachedForAYear() throws Exception {
        mvc.perform(get("/assets/app-0123abcd.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("spa asset")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=31536000")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")));
    }

    @Test
    void missingFilesStay404AndApiPathsNeverGetTheShell() throws Exception {
        mvc.perform(get("/assets/missing-00000000.js")).andExpect(status().isNotFound());
        mvc.perform(get("/favicon-missing.svg")).andExpect(status().isNotFound());
        // An unknown API path is never answered with the app shell (anonymous callers get 401 first).
        mvc.perform(get("/api/v1/no-such-endpoint").header("X-Forwarded-For", "203.0.113.200"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(not(containsString(INDEX_MARKER))));
    }

    @Test
    void onlyReadsArePublic() throws Exception {
        mvc.perform(post("/labs/product-crud")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }
}
