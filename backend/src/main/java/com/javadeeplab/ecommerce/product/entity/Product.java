package com.javadeeplab.ecommerce.product.entity;

import java.math.BigDecimal;

import com.javadeeplab.ecommerce.product.enums.ProductStatus;
import com.javadeeplab.shared.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Product of the e-commerce domain — the first vertical slice.
 * <ul>
 *   <li>{@code price} is BigDecimal / numeric(19,2): never double for money.</li>
 *   <li>{@code category} is LAZY: ManyToOne defaults to EAGER in JPA, which is a classic hidden N+1 source.</li>
 *   <li>{@code @Version} (from BaseEntity) gives optimistic locking.</li>
 *   <li>No {@code @DynamicUpdate}: Hibernate updates ALL columns on change — visible in the SQL console (lab topic).</li>
 * </ul>
 */
@Getter
@Setter
@Entity
@Table(name = "product")
public class Product extends BaseEntity {

    @Column(nullable = false, unique = true, length = 64)
    private String sku;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 2000)
    private String description;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "stock_quantity", nullable = false)
    private int stockQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductStatus status = ProductStatus.DRAFT;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;
}
