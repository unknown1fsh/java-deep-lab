package com.javadeeplab.security.oidc.service;

import com.javadeeplab.security.oidc.dto.OidcLabResult;
import com.javadeeplab.security.oidc.model.OidcExperiment;

public interface OidcLabService {
    OidcLabResult run(OidcExperiment experiment);
}
