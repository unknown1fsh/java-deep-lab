package com.javadeeplab.laboratory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.javadeeplab.laboratory.controller.LaboratoryController;
import com.javadeeplab.laboratory.service.SourceCodeService;
import com.javadeeplab.shared.i18n.RequestLocaleResolver;

import tools.jackson.databind.ObjectMapper;

class LaboratoryTranslationsTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void servesLocalizedCatalogThroughMvc() throws Exception {
        var resources = mock(ResourcePatternResolver.class);
        when(resources.getResource("classpath:laboratories/catalog.json")).thenReturn(jsonResource("""
                {"version":"1","groups":[{"id":"products","title":"Products","modules":[]}]}
                """));
        when(resources.getResource("classpath:laboratories/catalog.tr.json")).thenReturn(jsonResource("""
                {"/groups/0/title":"Ürünler"}
                """));
        when(resources.getResources("classpath:laboratories/labs/*.json")).thenReturn(new Resource[0]);
        var service = new LaboratoryServiceImpl(mapper, List.of(), resources);
        var mvc = MockMvcBuilders.standaloneSetup(new LaboratoryController(service, mock(SourceCodeService.class)))
                .setLocaleResolver(new RequestLocaleResolver())
                .build();

        String path = "/api/v1/laboratories/catalog";
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].title").value("Products"));
        mvc.perform(get(path).header("Accept-Language", "tr").locale(RequestLocaleResolver.TURKISH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].title").value("Ürünler"));
        mvc.perform(get(path).header("Accept-Language", "de").locale(Locale.GERMAN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].title").value("Products"));
        mvc.perform(get(path).param("lang", "tr").header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].title").value("Ürünler"));
    }

    private static Resource jsonResource(String json) {
        return new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void resolvesUrlAndWeightedHeadersWithEnglishFallback() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThat(RequestLocaleResolver.resolve(request)).isEqualTo(Locale.ENGLISH);
        request.addHeader("Accept-Language", "de");
        request.setPreferredLocales(List.of(Locale.GERMAN));
        assertThat(RequestLocaleResolver.resolve(request)).isEqualTo(Locale.ENGLISH);
        request.setPreferredLocales(List.of(Locale.GERMAN, Locale.forLanguageTag("tr-TR")));
        assertThat(RequestLocaleResolver.resolve(request)).isEqualTo(RequestLocaleResolver.TURKISH);
        request.setParameter("lang", "en");
        assertThat(RequestLocaleResolver.resolve(request)).isEqualTo(Locale.ENGLISH);
    }

    @Test
    void overlaysOnlyTextAndKeepsTheBaseIntact() {
        var base = mapper.readTree("""
                {"title":"Products","scenarios":[{"steps":[{"path":"/products","label":"List products"}]}]}
                """);
        var layer = mapper.readTree("""
                {"/title":"Ürünler","/scenarios/0/steps/0/label":"Ürünleri listele"}
                """);
        var translated = LaboratoryTranslations.overlay(base, layer, LaboratoryTranslations.LAB_TEXT, "test.tr.json");
        assertThat(translated.at("/title").asString()).isEqualTo("Ürünler");
        assertThat(translated.at("/scenarios/0/steps/0/path").asString()).isEqualTo("/products");
        assertThat(base.at("/title").asString()).isEqualTo("Products");
    }

    @Test
    void rejectsMissingOrStructuralTranslations() {
        var base = mapper.readTree("""
                {"title":"Products","id":"products"}
                """);
        assertThatThrownBy(() -> LaboratoryTranslations.overlay(
                        base, mapper.readTree("{}"), LaboratoryTranslations.LAB_TEXT, "test.tr.json"))
                .hasMessageContaining("no translation for /title");
        assertThatThrownBy(() -> LaboratoryTranslations.overlay(
                        base, mapper.readTree("""
                                {"/title":"Ürünler","/id":"other"}
                                """), LaboratoryTranslations.LAB_TEXT, "test.tr.json"))
                .hasMessageContaining("non-translatable pointer: /id");
    }
}
