package com.javadeeplab.laboratory.model;

import java.util.Map;

/** Real source of an application class, as packaged into the jar (ADR-009). */
public record SourceFile(String className, String path, String language, String content,
                         Map<String, Integer> methodLines) {
}
