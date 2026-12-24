package com.javadeeplab.database.nplusone.entity;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Order of the N+1 query lab (JPA-02). It deliberately does not extend BaseEntity: the table {@code lab_n1_order} only
 * has an id and a customer so the lab can focus on how Hibernate loads the {@code lines} collection. The mapping is
 * LAZY and carries no {@code @BatchSize}: the naive experiment must run one SELECT per order, and the batch-size
 * experiment turns batching on only for its own Hibernate session with {@code Session.setFetchBatchSize(25)}.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_n1_order")
public class LabOrder {

    @Id
    private Long id;

    @Column(nullable = false, length = 60)
    private String customer;

    @OneToMany(mappedBy = "order", fetch = FetchType.LAZY)
    private List<LabOrderLine> lines = new ArrayList<>();
}
