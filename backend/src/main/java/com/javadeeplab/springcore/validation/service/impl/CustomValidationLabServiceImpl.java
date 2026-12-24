package com.javadeeplab.springcore.validation.service.impl;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.javadeeplab.springcore.validation.constraint.DateRangeValidator;
import com.javadeeplab.springcore.validation.constraint.SkuValidator;
import com.javadeeplab.springcore.validation.dto.CustomValidationLabResult;
import com.javadeeplab.springcore.validation.dto.CustomValidationLabResult.Calculation;
import com.javadeeplab.springcore.validation.dto.FieldOnlyBooking;
import com.javadeeplab.springcore.validation.dto.RangeCheckedBooking;
import com.javadeeplab.springcore.validation.dto.SkuRequest;
import com.javadeeplab.springcore.validation.model.CustomValidationLabExperiment;
import com.javadeeplab.springcore.validation.service.CustomValidationLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/**
 * Runs one validation experiment on demo request records through the application's real {@code Validator} bean and
 * records two {@code OBSERVED} notes: one on the validator class that was exercised with the violations in
 * {@code data.violations}, and a final one with the checked facts in {@code data.calculations}. No repository or
 * database is touched.
 */
@Service
public class CustomValidationLabServiceImpl implements CustomValidationLabService {

    /** The custom field validator exercised by the custom-constraint experiment. */
    public static final String SKU_VALIDATOR = SkuValidator.class.getName();

    /** The class-level validator exercised by the cross-field-dates experiment. */
    public static final String DATE_RANGE_VALIDATOR = DateRangeValidator.class.getName();

    /**
     * The Hibernate Validator implementation behind {@code @NotNull}, the only validator that runs on
     * {@code FieldOnlyBooking}: both dates are present, so it reports no violation.
     */
    public static final String NOT_NULL_VALIDATOR =
            "org.hibernate.validator.internal.constraintvalidators.bv.NotNullValidator";

    static final String INVALID_SKU = "abc-1";
    static final String VALID_SKU = "ABC-1234";
    static final LocalDate CHECK_IN = LocalDate.of(2027, 1, 10);
    static final LocalDate CHECK_OUT = LocalDate.of(2027, 1, 5);
    static final LocalDate VALID_CHECK_IN = LocalDate.of(2027, 1, 5);
    static final LocalDate VALID_CHECK_OUT = LocalDate.of(2027, 1, 10);

    private static final String CLASS_NAME = CustomValidationLabServiceImpl.class.getName();

    private final Validator validator;
    private final TraceRecorder recorder;

    public CustomValidationLabServiceImpl(Validator validator, TraceRecorder recorder) {
        this.validator = validator;
        this.recorder = recorder;
    }

    @Override
    public CustomValidationLabResult run(CustomValidationLabExperiment experiment) {
        String slug = experiment.slug();
        Observed observed = switch (experiment) {
            case CUSTOM_CONSTRAINT -> customConstraint();
            case FIELD_ONLY_DATES -> fieldOnlyDates();
            case CROSS_FIELD_DATES -> crossFieldDates();
        };
        List<ViolationRow> violations = observed.violations();
        List<Calculation> calculations = observed.calculations();
        String methodName = methodName(experiment);

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "val01." + slug + ".title",
                                observed.titleArguments().toArray()))
                .observationType(ObservationType.OBSERVED)
                .className(observed.validatorClass())
                .methodName("isValid")
                .explanation(TraceText.get("val01." + slug + ".explanation"))
                .status(TraceStatus.SUCCESS)
                .data(Map.of(
                        "violations",
                        violations.stream()
                                .map(CustomValidationLabServiceImpl::asMap)
                                .toList())));

        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("val01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("val01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(CustomValidationLabServiceImpl::asMap)
                                .toList())));
        return new CustomValidationLabResult(slug, calculations);
    }

    /** Experiment 1: @ValidSku rejects abc-1 through the Spring-injected SkuRule and accepts ABC-1234. */
    /** True when SkuValidator can only be created with a SkuRule argument, i.e. by a dependency-injecting factory. */
    static boolean springBuiltSkuValidator() {
        return java.util.Arrays.stream(SkuValidator.class.getConstructors())
                .allMatch(constructor -> constructor.getParameterCount() == 1
                        && constructor.getParameterTypes()[0]
                                == com.javadeeplab.springcore.validation.constraint.SkuRule.class);
    }

    private Observed customConstraint() {
        Set<ConstraintViolation<SkuRequest>> rejected = validator.validate(new SkuRequest(INVALID_SKU));
        // SkuValidator has no no-arg constructor: Hibernate Validator alone could not create it, so a rejection proves
        // Spring's validator factory built it and injected SkuRule.
        boolean ruleInjected = springBuiltSkuValidator() && rejected.size() == 1;
        Set<ConstraintViolation<SkuRequest>> accepted = validator.validate(new SkuRequest(VALID_SKU));
        ConstraintViolation<SkuRequest> violation =
                rejected.stream().findFirst().orElse(null);

        List<ViolationRow> violations =
                rejected.stream().map(CustomValidationLabServiceImpl::row).toList();
        List<Calculation> calculations = List.of(
                number("violations for \"" + INVALID_SKU + "\"", rejected.size(), 1),
                text(
                        "violation property path",
                        violation == null ? null : violation.getPropertyPath().toString(),
                        "sku"),
                text("violation constraint", violation == null ? null : constraintName(violation), "ValidSku"),
                number("violations for \"" + VALID_SKU + "\"", accepted.size(), 0),
                bool("validator received the SkuRule bean", ruleInjected, true));
        return new Observed(violations, calculations, List.of(rejected.size(), INVALID_SKU), SKU_VALIDATOR);
    }

    /**
     * Experiment 2: FieldOnlyBooking only carries @NotNull on each date, so a check-out before check-in passes
     * validation with 0 violations.
     */
    private Observed fieldOnlyDates() {
        FieldOnlyBooking booking = new FieldOnlyBooking(CHECK_IN, CHECK_OUT);
        Set<ConstraintViolation<FieldOnlyBooking>> violations = validator.validate(booking);
        boolean checkOutBeforeCheckIn = booking.checkOut().isBefore(booking.checkIn());

        List<Calculation> calculations = List.of(
                number("violations", violations.size(), 0),
                bool("check-out is before check-in", checkOutBeforeCheckIn, true));
        return new Observed(
                List.of(),
                calculations,
                List.of(violations.size(), CHECK_OUT.toString(), CHECK_IN.toString()),
                NOT_NULL_VALIDATOR);
    }

    /** Experiment 3: @ValidDateRange rejects the same reversed range on the checkOut property and accepts a valid one. */
    private Observed crossFieldDates() {
        Set<ConstraintViolation<RangeCheckedBooking>> rejected =
                validator.validate(new RangeCheckedBooking(CHECK_IN, CHECK_OUT));
        ConstraintViolation<RangeCheckedBooking> violation =
                rejected.stream().findFirst().orElse(null);
        Set<ConstraintViolation<RangeCheckedBooking>> accepted =
                validator.validate(new RangeCheckedBooking(VALID_CHECK_IN, VALID_CHECK_OUT));

        List<ViolationRow> violations =
                rejected.stream().map(CustomValidationLabServiceImpl::row).toList();
        List<Calculation> calculations = List.of(
                number("violations", rejected.size(), 1),
                text(
                        "violation property path",
                        violation == null ? null : violation.getPropertyPath().toString(),
                        "checkOut"),
                text("violation constraint", violation == null ? null : constraintName(violation), "ValidDateRange"),
                number("violations for a valid range", accepted.size(), 0));
        return new Observed(violations, calculations, List.of(rejected.size(), "checkOut"), DATE_RANGE_VALIDATOR);
    }

    private static ViolationRow row(ConstraintViolation<?> violation) {
        return new ViolationRow(
                violation.getPropertyPath().toString(),
                constraintName(violation),
                violation.getMessage(),
                String.valueOf(violation.getInvalidValue()));
    }

    private static String constraintName(ConstraintViolation<?> violation) {
        return violation
                .getConstraintDescriptor()
                .getAnnotation()
                .annotationType()
                .getSimpleName();
    }

    private static String methodName(CustomValidationLabExperiment experiment) {
        return switch (experiment) {
            case CUSTOM_CONSTRAINT -> "customConstraint";
            case FIELD_ONLY_DATES -> "fieldOnlyDates";
            case CROSS_FIELD_DATES -> "crossFieldDates";
        };
    }

    private static Calculation text(String expression, Object value, Object expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "String", actual, wanted, actual.equals(wanted));
    }

    private static Calculation number(String expression, int value, int expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String text = String.valueOf(value);
        return new Calculation(
                expression, "Boolean", text, String.valueOf(expected), text.equals(String.valueOf(expected)));
    }

    private static Map<String, Object> asMap(ViolationRow violation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("propertyPath", violation.propertyPath());
        map.put("constraint", violation.constraint());
        map.put("message", violation.message());
        map.put("invalidValue", violation.invalidValue());
        return map;
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    private record ViolationRow(String propertyPath, String constraint, String message, String invalidValue) {}

    private record Observed(
            List<ViolationRow> violations,
            List<Calculation> calculations,
            List<Object> titleArguments,
            String validatorClass) {}
}
