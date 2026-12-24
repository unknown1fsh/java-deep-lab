package com.javadeeplab.database.nplusone.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.javadeeplab.database.nplusone.entity.LabOrder;

/**
 * Spring Data repository for the @EntityGraph experiment of the N+1 query lab (JPA-02). Only the entity-graph
 * experiment uses it; the other experiments issue their JPQL through the {@code EntityManager} directly so the four
 * strategies can be compared side by side.
 */
public interface LabOrderRepository extends JpaRepository<LabOrder, Long> {

    /**
     * Loads every order with its {@code lines} collection already initialized by the fetch plan of
     * {@code @EntityGraph}. {@code DISTINCT} collapses the joined rows back to one LabOrder each.
     */
    @EntityGraph(attributePaths = "lines")
    @Query("SELECT DISTINCT o FROM LabOrder o ORDER BY o.id")
    List<LabOrder> findAllWithLines();
}
