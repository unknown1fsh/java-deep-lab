package com.javadeeplab.database.osiv.service.impl;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.javadeeplab.database.nplusone.entity.LabOrder;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * The service phase of the open-in-view lab. Every method is {@code @Transactional(readOnly = true)}, so each call
 * goes through the Spring proxy of this bean and its transaction really ends when the method returns. With OSIV off
 * that also closes the EntityManager, so the returned {@link LabOrder} instances are detached and their lazy
 * {@code lines} collection cannot be initialized any more; with OSIV on the EntityManager bound by
 * {@code OpenEntityManagerInViewInterceptor} is reused and stays open for the view phase. The tables are the read-only
 * JPA-02 tables {@code lab_n1_order} and {@code lab_n1_order_line}, so nothing is ever written.
 */
@Service
public class OpenInViewOrderReader {

    static final String FIND_ORDER = "SELECT o FROM LabOrder o WHERE o.id = :id";
    static final String FIND_ORDERS = "SELECT o FROM LabOrder o WHERE o.id BETWEEN :from AND :to ORDER BY o.id";
    static final String FIND_ORDERS_WITH_LINES =
            "SELECT DISTINCT o FROM LabOrder o LEFT JOIN FETCH o.lines WHERE o.id BETWEEN :from AND :to ORDER BY o.id";

    @PersistenceContext
    private EntityManager entityManager;

    /** Loads one order by id without touching its lazy lines: one SELECT on lab_n1_order. */
    @Transactional(readOnly = true)
    public LabOrder findOrder(long id) {
        return entityManager
                .createQuery(FIND_ORDER, LabOrder.class)
                .setParameter("id", id)
                .getSingleResult();
    }

    /** Loads the orders in the inclusive id range with one query ordered by id; their lines stay lazy. */
    @Transactional(readOnly = true)
    public List<LabOrder> findOrders(long fromId, long toId) {
        return entityManager
                .createQuery(FIND_ORDERS, LabOrder.class)
                .setParameter("from", fromId)
                .setParameter("to", toId)
                .getResultList();
    }

    /** Loads the orders and their lines with LEFT JOIN FETCH in one query; DISTINCT returns each order once. */
    @Transactional(readOnly = true)
    public List<LabOrder> findOrdersWithLines(long fromId, long toId) {
        return entityManager
                .createQuery(FIND_ORDERS_WITH_LINES, LabOrder.class)
                .setParameter("from", fromId)
                .setParameter("to", toId)
                .getResultList();
    }
}
