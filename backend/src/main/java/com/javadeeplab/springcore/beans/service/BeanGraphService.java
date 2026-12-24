package com.javadeeplab.springcore.beans.service;

import com.javadeeplab.springcore.beans.dto.BeanGraphResult;
import com.javadeeplab.springcore.beans.model.BeanGraphExperiment;

/**
 * SC-01 (#106): reads the real running ApplicationContext as a bean dependency graph and runs two isolated child
 * context experiments, so bean wiring, scopes and constructor cycles are observed instead of simulated.
 */
public interface BeanGraphService {

    BeanGraphResult run(BeanGraphExperiment experiment);
}
