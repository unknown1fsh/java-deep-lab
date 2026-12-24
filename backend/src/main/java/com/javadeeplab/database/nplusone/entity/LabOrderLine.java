package com.javadeeplab.database.nplusone.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One line of an order in the N+1 query lab (JPA-02). The owning side of the association: {@code order_id} is the
 * foreign key and the {@code order} reference is LAZY so loading a line alone does not fetch its order.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_n1_order_line")
public class LabOrderLine {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private LabOrder order;

    @Column(nullable = false, length = 60)
    private String product;

    @Column(nullable = false)
    private Integer quantity;
}
