package com.javadeeplab.database.specification.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.javadeeplab.database.specification.entity.LabSpecProduct;

/**
 * Spring Data repository for the Dynamic Query Builder lab (SPEC-01). {@link JpaSpecificationExecutor} adds the
 * Specification query methods: {@code findAll(spec)}, paginated {@code findAll(spec, pageable)}, {@code findBy(spec,
 * queryFunction)} and {@code count(spec)}.
 */
public interface LabSpecProductRepository
        extends JpaRepository<LabSpecProduct, Long>, JpaSpecificationExecutor<LabSpecProduct> {}
