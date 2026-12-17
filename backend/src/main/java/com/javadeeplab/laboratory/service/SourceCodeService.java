package com.javadeeplab.laboratory.service;

import com.javadeeplab.laboratory.model.SourceFile;

public interface SourceCodeService {

    /** @param className fully qualified class name inside {@code com.javadeeplab} (inner classes allowed) */
    SourceFile load(String className);
}
