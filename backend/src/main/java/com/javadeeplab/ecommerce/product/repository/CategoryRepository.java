package com.javadeeplab.ecommerce.product.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.javadeeplab.ecommerce.product.entity.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {
}
