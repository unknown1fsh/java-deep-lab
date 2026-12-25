package com.javadeeplab.database.optimistic.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Unversioned stock row of the optimistic locking lab (LK-01), mapped to the same {@code lab_lk_stock} table as
 * {@link LabVersionedStock}. It deliberately has no {@code @Version} property: the table's {@code version} column is
 * mapped read-only ({@code insertable = false, updatable = false}), so Hibernate never writes it and never adds it to
 * a WHERE clause. Writers that read the same stock and merge their detached copies overwrite each other silently.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_lk_stock")
public class LabUnversionedStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(nullable = false, length = 40)
    private String product;

    @Column(nullable = false)
    private Integer stock;

    @Column(name = "version", nullable = false, insertable = false, updatable = false)
    private Long version;

    public LabUnversionedStock() {}
}
