package com.javadeeplab.shared.web;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the built frontend from {@code classpath:/static/} so the demo is one origin: no CORS, and SSE and the
 * WebSocket channel stay same-origin under the CSP's {@code connect-src 'self'}.
 * <ul>
 *   <li>{@code /assets/**} carry a content hash in their names: cached for a year and immutable.</li>
 *   <li>Any other existing file is served with {@code no-cache}, so a new deploy is picked up at once.</li>
 *   <li>A client route such as {@code /labs/product-crud} has no file: it gets {@code index.html} and React Router
 *       takes over. Backend paths and names with an extension never fall back: they stay 404.</li>
 * </ul>
 * Locally the jar has no {@code static/} folder (Vite serves the frontend), so nothing here changes development.
 */
@Configuration(proxyBeanMethods = false)
public class SpaWebConfig implements WebMvcConfigurer {

    static final String STATIC_LOCATION = "classpath:/static/";
    static final String INDEX = "index.html";
    private static final List<String> BACKEND_PREFIXES = List.of("api/", "actuator/", "v3/", "swagger-ui", "error");

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/assets/**")
                .addResourceLocations(STATIC_LOCATION + "assets/")
                .setCacheControl(
                        CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .resourceChain(true);
        registry.addResourceHandler("/**")
                .addResourceLocations(STATIC_LOCATION)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(true)
                .addResolver(new SpaFallbackResourceResolver());
    }

    static boolean isClientRoute(String resourcePath) {
        if (BACKEND_PREFIXES.stream().anyMatch(resourcePath::startsWith)) {
            return false;
        }
        String lastSegment = resourcePath.substring(resourcePath.lastIndexOf('/') + 1);
        return !lastSegment.contains(".");
    }

    /** Falls back to {@code index.html} for client routes; every other miss stays a miss. */
    static final class SpaFallbackResourceResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            Resource resource = super.getResource(resourcePath, location);
            if (resource != null || !isClientRoute(resourcePath)) {
                return resource;
            }
            return super.getResource(INDEX, location);
        }
    }
}
