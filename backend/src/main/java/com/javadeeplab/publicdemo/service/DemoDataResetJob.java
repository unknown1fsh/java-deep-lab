package com.javadeeplab.publicdemo.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.javadeeplab.laboratory.spi.LaboratoryResetHandler;

/**
 * Returns every resettable lab to its synthetic seed data on a fixed schedule, so whatever visitors change in the
 * public demo lasts at most one interval. The HTTP reset endpoint is closed in this profile; this job is the only way
 * data is reset there.
 */
@Component
@ConditionalOnBooleanProperty("lab.public-demo.enabled")
public class DemoDataResetJob {

    private static final Logger log = LoggerFactory.getLogger(DemoDataResetJob.class);

    private final List<LaboratoryResetHandler> handlers;

    public DemoDataResetJob(List<LaboratoryResetHandler> handlers) {
        this.handlers = handlers;
    }

    @Scheduled(
            initialDelayString = "${lab.public-demo.data-reset-interval:15m}",
            fixedDelayString = "${lab.public-demo.data-reset-interval:15m}")
    public void resetAll() {
        for (LaboratoryResetHandler handler : handlers) {
            try {
                LaboratoryResetHandler.ResetResult result = handler.reset();
                log.info("Public demo data reset: {} ({})", result.laboratoryId(), result.summary());
            } catch (RuntimeException e) {
                // One broken lab must not stop the others from being reset.
                log.error("Public demo data reset failed for {}", handler.laboratoryId(), e);
            }
        }
    }
}
