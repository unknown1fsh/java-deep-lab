package com.javadeeplab.database.optimistic.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

/**
 * Versioned stock row of the optimistic locking lab (LK-01). The {@code @Version} column makes Hibernate add
 * {@code version=?} to the WHERE clause of every UPDATE and increment it in the SET clause; when the UPDATE matches 0
 * rows because another transaction already bumped the version, Hibernate raises an optimistic lock failure.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_lk_stock")
public class LabVersionedStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(nullable = false, length = 40)
    private String product;

    @Column(nullable = false)
    private Integer stock;

    @Version
    @Column(nullable = false)
    private Long version;

    public LabVersionedStock() {}
}
