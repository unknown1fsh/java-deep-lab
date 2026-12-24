package com.javadeeplab.database.specification.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Product of the Dynamic Query Builder lab (SPEC-01). It deliberately carries {@code internalCost}, a column that is
 * not in the filter allowlist: the rejected-field experiment proves a filter tree naming it is rejected before any SQL
 * runs.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_spec_product")
public class LabSpecProduct {

    @Id
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 20)
    private String category;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private Integer stock;

    @Column(name = "internal_cost", nullable = false, precision = 10, scale = 2)
    private BigDecimal internalCost;
}
