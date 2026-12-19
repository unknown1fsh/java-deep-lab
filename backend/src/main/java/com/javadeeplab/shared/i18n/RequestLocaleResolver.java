package com.javadeeplab.shared.i18n;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.i18n.AbstractLocaleResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
public class RequestLocaleResolver extends AbstractLocaleResolver {

    public static final Locale TURKISH = Locale.forLanguageTag("tr");
    private static final List<Locale> SUPPORTED = List.of(Locale.ENGLISH, TURKISH);

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        return resolve(request);
    }

    public static Locale resolve(HttpServletRequest request) {
        String requested = request.getParameter("lang");
        if (requested != null) {
            Locale locale = Locale.forLanguageTag(requested);
            return SUPPORTED.stream()
                    .filter(candidate -> candidate.getLanguage().equals(locale.getLanguage()))
                    .findFirst()
                    .orElse(Locale.ENGLISH);
        }
        if (request.getHeader("Accept-Language") == null) {
            return Locale.ENGLISH;
        }
        for (Locale locale : Collections.list(request.getLocales())) {
            for (Locale candidate : SUPPORTED) {
                if (candidate.getLanguage().equals(locale.getLanguage())) {
                    return candidate;
                }
            }
        }
        return Locale.ENGLISH;
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        throw new UnsupportedOperationException("Use Accept-Language or the lang parameter");
    }
}
