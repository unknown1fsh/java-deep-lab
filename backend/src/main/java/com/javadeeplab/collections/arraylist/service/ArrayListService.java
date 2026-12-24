package com.javadeeplab.collections.arraylist.service;

import com.javadeeplab.collections.arraylist.dto.ArrayListResult;
import com.javadeeplab.collections.arraylist.model.ArrayListExperiment;

/** CO-02 (#93): models ArrayList capacity growth and checks the result against a real ArrayList in this JVM. */
public interface ArrayListService {

    ArrayListResult run(ArrayListExperiment experiment);
}
