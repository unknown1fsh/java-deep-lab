package com.javadeeplab.ecommerce.product.service.impl;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.javadeeplab.ecommerce.product.dto.request.CreateProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.PatchProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.UpdateProductRequest;
import com.javadeeplab.ecommerce.product.dto.response.CategorySummary;
import com.javadeeplab.ecommerce.product.dto.response.ProductResponse;
import com.javadeeplab.ecommerce.product.entity.Category;
import com.javadeeplab.ecommerce.product.entity.DynamicProduct;
import com.javadeeplab.ecommerce.product.entity.Product;
import com.javadeeplab.ecommerce.product.mapper.ProductMapper;
import com.javadeeplab.ecommerce.product.repository.CategoryRepository;
import com.javadeeplab.ecommerce.product.repository.DynamicProductRepository;
import com.javadeeplab.ecommerce.product.repository.ProductRepository;
import com.javadeeplab.ecommerce.product.service.ProductService;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.shared.web.PageResponse;

/**
 * Transaction boundaries are declared here, not in the controller. Read methods are {@code readOnly = true}.
 * <p>
 * Teaching points that are visible in the trace:
 * <ul>
 *   <li>{@link #update}: calls {@code save()} on an already MANAGED entity — no SQL happens at that call;
 *       the UPDATE comes at flush (commit).</li>
 *   <li>{@link #patch}: no {@code save()} at all — dirty checking alone produces the UPDATE.</li>
 *   <li>{@link #create}: no "exists by SKU" pre-check. The unique constraint is the source of truth; a pre-check
 *       would be a race (check-then-act) and still need the constraint.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductService {

    static final Set<String> SORTABLE_PROPERTIES = Set.of("name", "price", "createdAt", "stockQuantity", "sku", "id");

    private final ProductRepository productRepository;
    private final DynamicProductRepository dynamicProductRepository;
    private final CategoryRepository categoryRepository;
    private final ProductMapper productMapper;

    public ProductServiceImpl(
            ProductRepository productRepository,
            DynamicProductRepository dynamicProductRepository,
            CategoryRepository categoryRepository,
            ProductMapper productMapper) {
        this.productRepository = productRepository;
        this.dynamicProductRepository = dynamicProductRepository;
        this.categoryRepository = categoryRepository;
        this.productMapper = productMapper;
    }

    @Override
    public PageResponse<ProductResponse> findAll(Pageable pageable) {
        validateSort(pageable.getSort());
        return PageResponse.from(productRepository.findAll(pageable), productMapper::toResponse);
    }

    @Override
    public ProductResponse findById(Long id) {
        return productMapper.toResponse(loadProduct(id));
    }

    @Override
    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        Product product = productMapper.toEntity(request);
        product.setCategory(loadCategory(request.categoryId()));
        return productMapper.toResponse(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductResponse update(Long id, UpdateProductRequest request) {
        Product product = loadProduct(id);
        assertVersion(product.getId(), product.getVersion(), request.version());
        productMapper.updateEntity(request, product);
        if (!Objects.equals(product.getCategory().getId(), request.categoryId())) {
            product.setCategory(loadCategory(request.categoryId()));
        }
        // Redundant on a managed entity (dirty checking would do it) — kept on purpose to show that save()
        // itself issues no SQL here. Compare with patch().
        Product saved = productRepository.save(product);
        productRepository.flush();
        return productMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public ProductResponse patch(Long id, PatchProductRequest request) {
        Product product = loadProduct(id);
        assertVersion(product.getId(), product.getVersion(), request.version());
        productMapper.patchEntity(request, product);
        if (request.categoryId() != null
                && !Objects.equals(product.getCategory().getId(), request.categoryId())) {
            product.setCategory(loadCategory(request.categoryId()));
        }
        // No save(): the entity is MANAGED, Hibernate's dirty checking will write the changes at flush.
        // Flushing here makes the incremented @Version visible in the response.
        productRepository.flush();
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional
    public ProductResponse patchWithDynamicUpdate(Long id, PatchProductRequest request) {
        // Same row, same request shape as patch() — only the entity mapping differs (@DynamicUpdate).
        // Diff this method's trace against patch() in the Compare view: the SELECT is identical, the UPDATE
        // contains only the dirty columns (price, updated_at, updated_by, version) instead of all of them.
        DynamicProduct product = dynamicProductRepository
                .findWithCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
        assertVersion(product.getId(), product.getVersion(), request.version());
        productMapper.patchDynamicEntity(request, product);
        if (request.categoryId() != null
                && !Objects.equals(product.getCategory().getId(), request.categoryId())) {
            product.setCategory(loadCategory(request.categoryId()));
        }
        dynamicProductRepository.flush();
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        productRepository.delete(loadProduct(id));
    }

    @Override
    public List<CategorySummary> findCategories() {
        return categoryRepository.findAll(Sort.by("name")).stream()
                .map(productMapper::toSummary)
                .toList();
    }

    private Product loadProduct(Long id) {
        return productRepository
                .findWithCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    private Category loadCategory(Long id) {
        return categoryRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }

    /**
     * Application-level optimistic check against the version the client read. The {@code @Version} column still
     * protects the window between this check and the UPDATE (two concurrent requests with the same version).
     * Takes the version as a value so both entity mappings of the product table can use it.
     */
    private static void assertVersion(Long id, Long currentVersion, Long expectedVersion) {
        if (!Objects.equals(currentVersion, expectedVersion)) {
            throw new BusinessException(
                    ErrorCode.PRODUCT_VERSION_CONFLICT,
                    "Product " + id + " is at version " + currentVersion + " but the request was based on version "
                            + expectedVersion);
        }
    }

    private static void validateSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!SORTABLE_PROPERTIES.contains(order.getProperty())) {
                throw new BusinessException(
                        ErrorCode.INVALID_SORT_PROPERTY,
                        "Sorting by '" + order.getProperty() + "' is not allowed. Allowed: " + SORTABLE_PROPERTIES);
            }
        }
    }
}
