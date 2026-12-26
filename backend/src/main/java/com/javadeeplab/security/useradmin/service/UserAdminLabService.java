package com.javadeeplab.security.useradmin.service;

import com.javadeeplab.security.useradmin.dto.UserAdminLabResult;
import com.javadeeplab.security.useradmin.model.UserAdminExperiment;

public interface UserAdminLabService {

    UserAdminLabResult run(UserAdminExperiment experiment);
}
