package com.javadeeplab.laboratory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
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
}
