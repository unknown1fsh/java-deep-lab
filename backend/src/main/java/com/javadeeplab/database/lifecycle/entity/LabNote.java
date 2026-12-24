package com.javadeeplab.database.lifecycle.entity;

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
 * Minimal note entity for the JPA entity lifecycle lab (JPA-01). It deliberately does not extend BaseEntity: the lab
 * only needs an id, a mutable title and a {@code @Version} column so persist, flush, detach, merge, remove and dirty
 * checking can be observed without audit columns. Every experiment rolls its transaction back, so no row is kept.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_jpa_note")
public class LabNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String title;

    @Version
    @Column(nullable = false)
    private Long version;

    public LabNote() {}

    public LabNote(String title) {
        this.title = title;
    }
}
