package com.javadeeplab.laboratory.model;

import java.util.List;

/**
 * Navigation + honest implementation status of every module (brief §45 main navigation).
 * status: AVAILABLE | PARTIAL | PLANNED.
 */
public record LaboratoryCatalog(String version, List<ModuleGroup> groups) {

    public record ModuleGroup(String id, String title, List<Module> modules) {}

    public record Module(
            String id,
            String title,
            String icon,
            int phase,
            String status,
            String description,
            List<String> laboratoryIds) {}
}
