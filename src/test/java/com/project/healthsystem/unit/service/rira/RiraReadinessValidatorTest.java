package com.project.healthsystem.unit.service.rira;

import com.project.healthsystem.model.Status;
import com.project.healthsystem.service.rira.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RiraReadinessValidatorTest {
    private final RiraReadinessValidator validator = new RiraReadinessValidator(new RiraCodeMapper());
    @Test void aggregatesIssuesWithoutGeneratingJson() {
        var fixture = new RiraBundleGeneratorTest(); fixture.author = null; fixture.requestDate = null;
        var check = validator.validate(fixture.data(), fixture.context);
        assertTrue(check.issues().stream().anyMatch(i -> i.field().equals("authorInstituition.cnes")));
        assertTrue(check.issues().stream().anyMatch(i -> i.field().equals("requestedAt")));
    }
    @Test void absenceRequiresExplicitDateAndNeverFallsBackToSchedule() {
        var fixture = new RiraBundleGeneratorTest(); fixture.status = Status.NO_SHOW; fixture.performed = null;
        var check = validator.validate(fixture.data(), fixture.context);
        assertTrue(check.issues().stream().anyMatch(i -> i.field().equals("performedAt")));
        assertNull(fixture.performed); assertNotNull(fixture.start);
    }
}
