package com.javadeeplab.springcore.validation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.springcore.validation.constraint.DateRangeValidator;
import com.javadeeplab.springcore.validation.constraint.SkuRule;
import com.javadeeplab.springcore.validation.constraint.SkuValidator;
import com.javadeeplab.springcore.validation.dto.CustomValidationLabResult;
import com.javadeeplab.springcore.validation.dto.CustomValidationLabResult.Calculation;
import com.javadeeplab.springcore.validation.model.CustomValidationLabExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.validation.Validator;

class CustomValidationLabServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final CustomValidationLabServiceImpl service =
            new CustomValidationLabServiceImpl(springValidator(), recorder);

    @Test
    @Timeout(20)
    void customConstraintRejectsAbc1AndAcceptsAbc1234ThroughTheSpringInjectedRule() {
        CustomValidationLabResult result = service.run(CustomValidationLabExperiment.CUSTOM_CONSTRAINT);

        assertThat(result.experiment()).isEqualTo("custom-constraint");
        assertThat(calculation(result, "violations for \"abc-1\""))
                .isEqualTo(new Calculation("violations for \"abc-1\"", "Integer", "1", "1", true));
        assertThat(calculation(result, "violation property path"))
                .isEqualTo(new Calculation("violation property path", "String", "sku", "sku", true));
        assertThat(calculation(result, "violation constraint"))
                .isEqualTo(new Calculation("violation constraint", "String", "ValidSku", "ValidSku", true));
        assertThat(calculation(result, "violations for \"ABC-1234\""))
                .isEqualTo(new Calculation("violations for \"ABC-1234\"", "Integer", "0", "0", true));
        assertThat(calculation(result, "validator received the SkuRule bean"))
                .isEqualTo(new Calculation("validator received the SkuRule bean", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(5);
    }

    @Test
    @Timeout(20)
    void fieldOnlyDatesAcceptsAReversedRange() {
        CustomValidationLabResult result = service.run(CustomValidationLabExperiment.FIELD_ONLY_DATES);

        assertThat(result.experiment()).isEqualTo("field-only-dates");
        assertThat(calculation(result, "violations"))
                .isEqualTo(new Calculation("violations", "Integer", "0", "0", true));
        assertThat(calculation(result, "check-out is before check-in"))
                .isEqualTo(new Calculation("check-out is before check-in", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(2);
    }

    @Test
    @Timeout(20)
    void crossFieldDatesRejectsTheReversedRangeOnCheckOutAndAcceptsAValidRange() {
        CustomValidationLabResult result = service.run(CustomValidationLabExperiment.CROSS_FIELD_DATES);

        assertThat(result.experiment()).isEqualTo("cross-field-dates");
        assertThat(calculation(result, "violations"))
                .isEqualTo(new Calculation("violations", "Integer", "1", "1", true));
        assertThat(calculation(result, "violation property path"))
                .isEqualTo(new Calculation("violation property path", "String", "checkOut", "checkOut", true));
        assertThat(calculation(result, "violation constraint"))
                .isEqualTo(new Calculation("violation constraint", "String", "ValidDateRange", "ValidDateRange", true));
        assertThat(calculation(result, "violations for a valid range"))
                .isEqualTo(new Calculation("violations for a valid range", "Integer", "0", "0", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(4);
    }

    @Test
    @Timeout(20)
    void recordsTheViolationsOnTheValidatorAndTheCheckedFactsAsObservedNotes() {
        service.run(CustomValidationLabExperiment.CUSTOM_CONSTRAINT);

        List<TraceEvent> events = recorded(2);
        TraceEvent validation = events.get(0);
        assertThat(validation.eventType()).isEqualTo(EventType.NOTE);
        assertThat(validation.layer()).isEqualTo(Layer.SERVICE);
        assertThat(validation.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(validation.className()).isEqualTo(SkuValidator.class.getName());
        assertThat(validation.methodName()).isEqualTo("isValid");
        assertThat(validation.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(validation.title()).isEqualTo("A custom @ValidSku constraint: 1 violation(s) for abc-1");
        assertThat(validation.explanation()).isNotBlank();
        assertThat(validation.data()).containsOnlyKeys("violations");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> violations =
                (List<Map<String, Object>>) validation.data().get("violations");
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0)).containsOnlyKeys("propertyPath", "constraint", "message", "invalidValue");
        assertThat(violations.get(0))
                .containsEntry("propertyPath", "sku")
                .containsEntry("constraint", "ValidSku")
                .containsEntry("message", "must match the SKU pattern like ABC-1234")
                .containsEntry("invalidValue", "abc-1");

        TraceEvent checked = events.get(1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(CustomValidationLabServiceImpl.class.getName());
        assertThat(checked.methodName()).isEqualTo("customConstraint");
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 5 validation facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(5);
        assertThat(calculationRows(checked))
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
    }

    @Test
    @Timeout(20)
    void eachExperimentNamesTheValidatorThatWasExercised() {
        service.run(CustomValidationLabExperiment.FIELD_ONLY_DATES);
        List<TraceEvent> fieldOnly = recorded(2);
        assertThat(fieldOnly.get(0).className()).isEqualTo(CustomValidationLabServiceImpl.NOT_NULL_VALIDATOR);
        assertThat(fieldOnly.get(0).methodName()).isEqualTo("isValid");
        assertThat(fieldOnly.get(0).title())
                .isEqualTo(
                        "Field constraints cannot compare two fields: 0 violation(s); check-out 2027-01-05 is before check-in 2027-01-10");
        assertThat(violationRows(fieldOnly.get(0))).isEmpty();
        assertThat(fieldOnly.get(1).methodName()).isEqualTo("fieldOnlyDates");
        assertThat(fieldOnly.get(1).title())
                .isEqualTo("Checked 2 validation facts; 0 differ from the observed results");
        assertThat(calculationRows(fieldOnly.get(1))).hasSize(2);

        TraceRecorder otherRecorder = mock(TraceRecorder.class);
        CustomValidationLabServiceImpl otherService =
                new CustomValidationLabServiceImpl(springValidator(), otherRecorder);
        otherService.run(CustomValidationLabExperiment.CROSS_FIELD_DATES);
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(otherRecorder, times(2)).record(captor.capture());
        List<TraceEvent> crossField = captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
        TraceEvent validation = crossField.get(0);
        assertThat(validation.className()).isEqualTo(DateRangeValidator.class.getName());
        assertThat(validation.methodName()).isEqualTo("isValid");
        assertThat(validation.title())
                .isEqualTo("A class-level constraint catches the date range: 1 violation(s) on checkOut");
        List<Map<String, Object>> violations = violationRows(validation);
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0))
                .containsEntry("propertyPath", "checkOut")
                .containsEntry("constraint", "ValidDateRange")
                .containsEntry("message", "check-out date must not be before check-in date")
                .containsEntry("invalidValue", "RangeCheckedBooking[checkIn=2027-01-10, checkOut=2027-01-05]");
        assertThat(crossField.get(1).methodName()).isEqualTo("crossFieldDates");
        assertThat(crossField.get(1).title())
                .isEqualTo("Checked 4 validation facts; 0 differ from the observed results");
        assertThat(calculationRows(crossField.get(1))).hasSize(4);
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> CustomValidationLabExperiment.fromSlug("pattern-regex"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Custom validation experiment");
    }

    /**
     * Builds a validator the way Spring Boot does: a LocalValidatorFactoryBean wired to a real Spring context, so its
     * SpringConstraintValidatorFactory creates SkuValidator as a Spring bean and injects the SkuRule component.
     */
    private static Validator springValidator() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(SkuRule.class);
        context.refresh();
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.setApplicationContext(context);
        validator.afterPropertiesSet();
        return validator;
    }

    private static Calculation calculation(CustomValidationLabResult result, String expression) {
        return result.calculations().stream()
                .filter(calculation -> calculation.expression().equals(expression))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No calculation: " + expression));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> violationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("violations");
    }

    private List<TraceEvent> recorded(int times) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(times)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
