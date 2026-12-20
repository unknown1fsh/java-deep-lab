package com.javadeeplab.laboratory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.javadeeplab.laboratory.model.SourceFile;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ResourceNotFoundException;

class SourceCodeServiceImplTest {

    private final SourceCodeServiceImpl service = new SourceCodeServiceImpl();

    @ParameterizedTest
    @ValueSource(
            strings = {
                "../../etc/passwd",
                "java.lang.String",
                "com.javadeeplab..Foo",
                "com.javadeeplab.trace/../../application",
                "com.javadeeplab.trace.service.traceStore",
                ""
            })
    void rejectsAnythingThatIsNotAProjectClassName(String className) {
        assertThatThrownBy(() -> service.load(className)).isInstanceOf(BusinessException.class);
    }

    @Test
    void reportsMissingSourcesAsNotFound() {
        assertThatThrownBy(() -> service.load("com.javadeeplab.DoesNotExist"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void loadsPackagedSourceAndIndexesMethods() {
        SourceFile file = service.load("com.javadeeplab.ecommerce.product.service.impl.ProductServiceImpl$Inner");

        assertThat(file.className()).isEqualTo("com.javadeeplab.ecommerce.product.service.impl.ProductServiceImpl");
        assertThat(file.content()).contains("class ProductServiceImpl");
        assertThat(file.methodLines())
                .containsKeys("findAll", "create", "patch", "assertVersion")
                .doesNotContainKeys("if", "return", "new");
    }

    /**
     * CodeQL java/polynomial-redos regression guard: a long word-run followed by a long space-run is the
     * worst case for an ambiguous {@code [\w\s]+\s+} quantifier pair (quadratic backtracking). The
     * possessive, whitespace-free token regex must stay linear — and must not report a method either.
     */
    @Test
    @Timeout(5)
    void methodLinesStaysLinearOnAdversarialInput() {
        String hostile = "x".repeat(100_000) + " ".repeat(100_000) + "y".repeat(100_000);

        assertThat(SourceCodeServiceImpl.methodLines(hostile)).isEmpty();
    }

    @Test
    void methodLinesStillMatchesDeclarationsWithGenericsAndAnnotations() {
        String source = String.join(
                "\n",
                "class Sample {",
                "    @Override",
                "    public Map<String, Integer> findAll(String q) {",
                "        return Map.of();",
                "    }",
                "",
                "    void create(Map<String, List<Foo>> items) {",
                "        doWork(items);",
                "    }",
                "}");

        assertThat(SourceCodeServiceImpl.methodLines(source))
                .containsEntry("findAll", 3)
                .containsEntry("create", 7)
                .doesNotContainKeys("doWork", "return");
    }
}
