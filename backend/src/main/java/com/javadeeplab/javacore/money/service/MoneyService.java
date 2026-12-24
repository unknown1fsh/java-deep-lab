package com.javadeeplab.javacore.money.service;

import com.javadeeplab.javacore.money.dto.MoneyResult;
import com.javadeeplab.javacore.money.model.MoneyExperiment;

/** JC-03 (#86): runs a money calculation with double or BigDecimal in this JVM and traces each result. */
public interface MoneyService {

    MoneyResult run(MoneyExperiment experiment);
}
