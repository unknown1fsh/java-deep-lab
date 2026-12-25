package com.javadeeplab.database.pessimistic.entity;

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
 * Job row of the pessimistic locking lab (LK-02). Each experiment seeds five rows ({@code job-1} to {@code job-5})
 * under its own UUID run id and deletes them again. A raw JDBC connection takes row locks with plain
 * {@code SELECT ... FOR UPDATE} or {@code FOR SHARE}; contender B locks the same rows through JPA with
 * {@code LockModeType.PESSIMISTIC_WRITE} or {@code PESSIMISTIC_READ}, where Hibernate appends the lock clause to the
 * generated SELECT.
 */
@Getter
@Setter
@Entity
@Table(name = "lab_lk_job")
public class LabLockJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(nullable = false, length = 20)
    private String status;

    public LabLockJob() {}
}
