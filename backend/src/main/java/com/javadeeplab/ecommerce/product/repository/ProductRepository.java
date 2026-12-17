package com.javadeeplab.ecommerce.product.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.javadeeplab.ecommerce.product.entity.Product;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** EntityGraph: fetch category in the same query. Without it, mapping N products = N extra SELECTs (N+1). */
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Product> findAll(Pageable pageable);

    @EntityGraph(attributePaths = "category")
    Optional<Product> findWithCategoryById(Long id);
}
