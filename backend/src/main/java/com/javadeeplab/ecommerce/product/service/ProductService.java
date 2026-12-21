package com.javadeeplab.ecommerce.product.service;

import java.util.List;

import org.springframework.data.domain.Pageable;

import com.javadeeplab.ecommerce.product.dto.request.CreateProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.PatchProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.UpdateProductRequest;
import com.javadeeplab.ecommerce.product.dto.response.CategorySummary;
import com.javadeeplab.ecommerce.product.dto.response.ProductResponse;
import com.javadeeplab.shared.web.PageResponse;

/**
 * Product use cases. Callers depend on this interface; the transactional proxy wraps {@code ProductServiceImpl}.
 */
public interface ProductService {

    PageResponse<ProductResponse> findAll(Pageable pageable);

    ProductResponse findById(Long id);

    ProductResponse create(CreateProductRequest request);

    ProductResponse update(Long id, UpdateProductRequest request);

    ProductResponse patch(Long id, PatchProductRequest request);

    /**
     * Compare variant (NEW-01): the same partial update loaded through the {@code @DynamicUpdate} mapping of the
     * same table, so its UPDATE writes only the dirty columns. Diff its trace against {@link #patch}.
     */
    ProductResponse patchWithDynamicUpdate(Long id, PatchProductRequest request);

    void delete(Long id);

    List<CategorySummary> findCategories();
}
