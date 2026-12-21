package com.javadeeplab.ecommerce.product.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.javadeeplab.ecommerce.product.entity.DynamicProduct;

/**
 * Loads rows of the shared {@code product} table as {@link DynamicProduct} — the {@code @DynamicUpdate} mapping
 * used only by the compare scenario. Reads and writes the same rows {@code ProductRepository} serves.
 */
public interface DynamicProductRepository extends JpaRepository<DynamicProduct, Long> {

    @EntityGraph(attributePaths = "category")
    Optional<DynamicProduct> findWithCategoryById(Long id);
}
