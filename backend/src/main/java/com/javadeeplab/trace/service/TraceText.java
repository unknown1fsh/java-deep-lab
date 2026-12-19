package com.javadeeplab.trace.service;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;

/** Localizes instructional trace text in the language of the request that produced the event. */
public final class TraceText {

    private static final String BUNDLE = "trace_messages";
    private static final ResourceBundle.Control NO_SYSTEM_FALLBACK =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private TraceText() {}

    public static String get(String key, Object... arguments) {
        Locale locale =
                TraceContextHolder.current().map(TraceContext::getLocale).orElse(Locale.ENGLISH);
        String template =
                ResourceBundle.getBundle(BUNDLE, locale, NO_SYSTEM_FALLBACK).getString(key);
        return arguments.length == 0
                ? template
                : new MessageFormat(template.replace("'", "''"), locale).format(arguments);
    }
}
