package com.javadeeplab.collections.hashmap.service;

import com.javadeeplab.collections.hashmap.dto.HashMapResult;
import com.javadeeplab.collections.hashmap.model.HashMapExperiment;

/** CO-01 (#91): models a HashMap put path and checks the result against a real HashMap in this JVM. */
public interface HashMapService {

    HashMapResult run(HashMapExperiment experiment);
}
