package com.javadeeplab.springcore.validation.service;

import com.javadeeplab.springcore.validation.dto.CustomValidationLabResult;
import com.javadeeplab.springcore.validation.model.CustomValidationLabExperiment;

/**
 * VAL-01 (#112): validates demo request records with the application's real {@code jakarta.validation.Validator} bean
 * so the custom {@code @ValidSku} constraint, the field-only date check and the class-level {@code @ValidDateRange}
 * constraint are observed instead of simulated.
 */
public interface CustomValidationLabService {

    CustomValidationLabResult run(CustomValidationLabExperiment experiment);
}
