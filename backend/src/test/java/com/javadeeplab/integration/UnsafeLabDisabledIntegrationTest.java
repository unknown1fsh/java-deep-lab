package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.security.unsafe.controller.UnsafeLabController;

/** Without the unsafe-lab profile (as on the live demo) the lab does not exist at all. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
@Timeout(30)
class UnsafeLabDisabledIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApplicationContext context;

    @Test
    void endpointAndCatalogEntryAreAbsent() throws Exception {
        assertThat(context.getBeanNamesForType(UnsafeLabController.class)).isEmpty();
        mvc.perform(get("/api/v1/labs/security/unsafe/sqli")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/laboratories/unsafe-lab")).andExpect(status().isNotFound());
        for (String path : new String[] {"/api/v1/laboratories/catalog", "/api/v1/laboratories"}) {
            String body = mvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString(StandardCharsets.UTF_8);
            assertThat(body).doesNotContain("unsafe-lab", "sec-unsafe-lab");
        }
    }
}
