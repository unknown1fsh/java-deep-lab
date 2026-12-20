package com.javadeeplab.laboratory.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import com.javadeeplab.laboratory.model.SourceFile;
import com.javadeeplab.laboratory.service.SourceCodeService;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ResourceNotFoundException;

/**
 * Serves application sources packaged under {@code lab-sources/} (ADR-009).
 * <p>
 * Security: the input is a class name, not a path. It must match a strict Java identifier pattern inside
 * {@code com.javadeeplab}; it is then converted to a path by us. No '/', '\\' or '..' can ever reach the resolver.
 */
@Service
public class SourceCodeServiceImpl implements SourceCodeService {

    private static final Pattern CLASS_NAME =
            Pattern.compile("com\\.javadeeplab(\\.[a-z][a-z0-9_]*)*\\.[A-Z][A-Za-z0-9_]*(\\$[A-Za-z0-9_]+)*");
    /**
     * Linear-time method declaration matcher (CodeQL {@code java/polynomial-redos}).
     * <p>
     * Every repeated part is anchored and uses possessive quantifiers ({@code ++}/{@code *+}), and no two
     * adjacent quantifiers share characters, so backtracking is bounded and no input can force
     * super-linear matching. Tokens cannot contain whitespace; separators are the mandatory
     * {@code \s++} runs between them. Trade-off: a space between the method name and its opening
     * parenthesis ({@code foo (}) is no longer recognised — palantir-java-format never emits that style.
     */
    private static final Pattern METHOD_DECLARATION = Pattern.compile(
            "^\\s*(?:@\\w++(?:\\([^)]*\\))?\\s++)*+(?:(?:public|protected|private|static|final|default|synchronized|abstract)\\s++)*+"
                    + "(?:[\\w<>\\[\\],.?]++\\s++)+(\\w++)\\s*\\(",
            Pattern.MULTILINE);

    private static final java.util.Set<String> KEYWORDS =
            java.util.Set.of("if", "for", "while", "switch", "catch", "return", "new", "throw", "else", "synchronized");

    @Override
    public SourceFile load(String className) {
        if (className == null || !CLASS_NAME.matcher(className).matches()) {
            throw new BusinessException(
                    ErrorCode.MALFORMED_REQUEST, "className must be a fully qualified class inside com.javadeeplab");
        }
        String outerClass = className.contains("$") ? className.substring(0, className.indexOf('$')) : className;
        String path = "lab-sources/" + outerClass.replace('.', '/') + ".java";
        ClassPathResource resource = new ClassPathResource(path);
        if (!resource.exists()) {
            throw new ResourceNotFoundException("Source", outerClass);
        }
        try (InputStream in = resource.getInputStream()) {
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return new SourceFile(
                    outerClass, path.substring("lab-sources/".length()), "java", content, methodLines(content));
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read " + path, ex);
        }
    }

    /** First line number (1-based) of each method name; good enough to jump the editor to a method. */
    static Map<String, Integer> methodLines(String content) {
        Map<String, Integer> lines = new LinkedHashMap<>();
        Matcher matcher = METHOD_DECLARATION.matcher(content);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (KEYWORDS.contains(name)) {
                continue;
            }
            int line = 1
                    + (int) content.substring(0, matcher.start(1))
                            .chars()
                            .filter(c -> c == '\n')
                            .count();
            lines.putIfAbsent(name, line);
        }
        return lines;
    }
}
