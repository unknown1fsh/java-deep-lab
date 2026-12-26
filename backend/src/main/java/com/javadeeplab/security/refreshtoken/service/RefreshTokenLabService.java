package com.javadeeplab.security.refreshtoken.service;

import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult;
import com.javadeeplab.security.refreshtoken.model.RefreshTokenExperiment;

public interface RefreshTokenLabService {

    RefreshTokenLabResult run(RefreshTokenExperiment experiment);
}
