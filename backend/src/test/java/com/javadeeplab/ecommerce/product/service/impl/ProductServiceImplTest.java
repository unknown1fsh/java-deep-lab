package com.javadeeplab.ecommerce.product.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import com.javadeeplab.ecommerce.product.dto.request.PatchProductRequest;
import com.javadeeplab.ecommerce.product.entity.Product;
import com.javadeeplab.ecommerce.product.mapper.ProductMapper;
import com.javadeeplab.ecommerce.product.repository.CategoryRepository;
import com.javadeeplab.ecommerce.product.repository.ProductRepository;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ResourceNotFoundException;

@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductMapper productMapper;

    @InjectMocks
    private ProductServiceImpl service;

    @Test
    void rejectsSortPropertiesOutsideTheAllowList() {
        // Sorting by an arbitrary property would let clients sort by internal columns (or fail with a 500).
        assertThatThrownBy(() -> service.findAll(PageRequest.of(0, 20, Sort.by("passwordHash"))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_SORT_PROPERTY);
        verifyNoInteractions(productRepository);
    }

    @Test
    void rejectsPatchBasedOnAStaleVersion() {
        Product product = productWithVersion(3L);
        when(productRepository.findWithCategoryById(7L)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service.patch(7L, patch(BigDecimal.TEN, 2L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PRODUCT_VERSION_CONFLICT);
        verify(productMapper, never()).patchEntity(any(), any());
        verify(productRepository, never()).flush();
    }

    @Test
    void patchReliesOnDirtyCheckingInsteadOfSave() {
        Product product = productWithVersion(3L);
        when(productRepository.findWithCategoryById(7L)).thenReturn(Optional.of(product));

        service.patch(7L, patch(BigDecimal.TEN, 3L));

        verify(productMapper).patchEntity(any(), any());
        verify(productRepository).flush();
        verify(productRepository, never()).save(any());
    }

    @Test
    void missingProductIsReportedAsNotFound() {
        when(productRepository.findWithCategoryById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void allowListContainsOnlyPublicColumns() {
        assertThat(ProductServiceImpl.SORTABLE_PROPERTIES).doesNotContain("version", "createdBy", "updatedBy");
    }

    private static PatchProductRequest patch(BigDecimal price, Long version) {
        return new PatchProductRequest(null, null, price, null, null, null, null, version);
    }

    private static Product productWithVersion(long version) {
        Product product = new Product();
        ReflectionTestUtils.setField(product, "id", 7L);
        ReflectionTestUtils.setField(product, "version", version);
        return product;
    }
}
