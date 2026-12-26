package com.javadeeplab.security.permissionmatrix.service;

import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult;
import com.javadeeplab.security.permissionmatrix.model.PermissionMatrixExperiment;

public interface PermissionMatrixLabService {

    PermissionMatrixLabResult run(PermissionMatrixExperiment experiment);
}
