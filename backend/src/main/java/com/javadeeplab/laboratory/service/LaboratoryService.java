package com.javadeeplab.laboratory.service;

import java.util.List;

import com.javadeeplab.laboratory.model.LaboratoryCatalog;
import com.javadeeplab.laboratory.model.LaboratoryDefinition;
import com.javadeeplab.laboratory.spi.LaboratoryResetHandler;

public interface LaboratoryService {

    LaboratoryCatalog catalog();

    List<LaboratoryDefinition> laboratories();

    LaboratoryDefinition laboratory(String id);

    LaboratoryResetHandler.ResetResult reset(String id);
}
