package com.javadeeplab.ecommerce.product.entity;

import java.math.BigDecimal;

import org.hibernate.annotations.DynamicUpdate;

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
 * Second JPA mapping of the SAME {@code product} table, this time with {@code @DynamicUpdate}: at flush Hibernate
 * builds the UPDATE from the dirty properties only, instead of reusing the one cached statement that always
 * writes every column (see {@link Product}).
 * <p>
 * Teaching purpose (compare scenario {@code patch-product-dynamic}): both mappings patch the same row through
 * the same request shape, so the Compare view isolates the ONE difference — the SET clause. Watch for:
 * <ul>
 *   <li>Write amplification: without {@code @DynamicUpdate} unchanged columns are rewritten (trigger/audit impact).</li>
 *   <li>Statement variety: with {@code @DynamicUpdate} every distinct dirty-column combination is a different SQL
 *       string, which defeats JDBC statement caching and the database plan cache.</li>
 *   <li>{@code @Version} is always in the SET clause either way — optimistic locking does not depend on the mode.</li>
 * </ul>
 */
@Getter
@Setter
@Entity
@DynamicUpdate
@Table(name = "product")
public class DynamicProduct extends BaseEntity {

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
