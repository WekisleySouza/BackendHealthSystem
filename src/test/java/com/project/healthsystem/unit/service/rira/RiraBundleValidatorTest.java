package com.project.healthsystem.unit.service.rira;

import com.fasterxml.jackson.databind.node.*;
import com.project.healthsystem.config.RiraValidationConfig;
import com.project.healthsystem.service.rira.RiraBundleValidator;
import com.project.healthsystem.service.rira.dto.RiraValidationResult;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.project.healthsystem.model.Status;
import org.springframework.beans.factory.ObjectProvider;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RiraBundleValidatorTest {
    RiraBundleValidator validator;
    @BeforeAll void loadOfficialPackagesOnce() throws Exception {
        var engine = new RiraValidationConfig().riraValidationEngine();
        ObjectProvider<RiraValidationConfig.Engine> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(engine);
        validator = new RiraBundleValidator(provider);
    }
    ObjectNode bundle() { return new RiraBundleGeneratorTest().generate().bundle(); }
    @Test void validatesGeneratedDocumentAgainstRealProfiles() {
        var result = validator.validate(bundle());
        assertEquals(RiraValidationResult.Status.VALID, result.status(), result.messages().toString());
    }
    @ParameterizedTest @EnumSource(Status.class)
    void validatesEveryMappedStatusIncludingAbsence(Status status) {
        var fixture = new RiraBundleGeneratorTest(); fixture.status = status;
        var generated = fixture.generate(); assertNotNull(generated.bundle(), generated.issues().toString());
        var result = validator.validate(generated.bundle());
        assertEquals(RiraValidationResult.Status.VALID, result.status(), result.messages().toString());
    }
    @Test void unknownTerminologyIsNotAcceptedAsValidated() {
        var b = bundle(); ((ObjectNode)b.at("/entry/2/resource/code/coding/0")).put("system", "http://invalid.local/unknown-codes");
        var result = validator.validate(b); assertFalse(result.valid());
        assertEquals(RiraValidationResult.Status.INCOMPLETE, result.status(), result.messages().toString());
        assertTrue(result.messages().stream().anyMatch(m -> m.code().equals("TERMINOLOGY_UNAVAILABLE")));
    }
    @Test void cannotBypassRiraValidationByRemovingProfile() {
        var b = bundle(); ((ObjectNode)b.at("/entry/2/resource")).remove("meta");
        var result = validator.validate(b); assertFalse(result.valid());
        assertTrue(result.messages().stream().anyMatch(m -> m.code().equals("MISSING_PROFILE")));
    }
    @Test void rejectsBrokenReferences() {
        var b = bundle(); ((ObjectNode)b.at("/entry/1/resource/basedOn/0")).put("reference", "urn:uuid:00000000-0000-0000-0000-000000000000");
        var result = validator.validate(b); assertFalse(result.valid());
        assertTrue(result.messages().stream().anyMatch(m -> m.code().equals("UNRESOLVED_REFERENCE")));
    }
    @Test void rejectsMissingRequiredFieldUsingOfficialProfile() {
        var b = bundle(); ((ObjectNode)b.at("/entry/2/resource")).remove("requester");
        var result = validator.validate(b); assertFalse(result.valid());
        assertTrue(result.messages().stream().anyMatch(m -> m.message().contains("requester")), result.messages().toString());
    }
    @Test void rejectsUnknownProcedureCodeUsingOfficialTerminology() {
        var b = bundle(); ((ObjectNode)b.at("/entry/2/resource/code/coding/0")).put("code", "9999999999");
        var result = validator.validate(b); assertFalse(result.valid());
        assertTrue(result.messages().stream().anyMatch(m -> m.message().contains("9999999999")), result.messages().toString());
    }
    @Test void failureToMatchExistingProfileIsInvalidNotIncomplete() {
        var b = bundle();
        ((ObjectNode)b.at("/entry/1/resource/serviceType/0/coding/0")).put("code", "9999999999");
        ((ObjectNode)b.at("/entry/2/resource/code/coding/0")).put("code", "9999999999");
        var result = validator.validate(b);
        assertTrue(result.messages().stream().anyMatch(m -> m.message().startsWith("Unable to find a profile match for ")),
            result.messages().toString());
        assertEquals(RiraValidationResult.Status.INVALID, result.status(), result.messages().toString());
    }

    @Test void rejectsReversedPeriodAndInconsistentStatus() {
        var b = bundle(); ((ObjectNode)b.at("/entry/1/resource")).put("end", "2026-10-01T10:00:00-03:00");
        assertFalse(validator.validate(b).valid());
        b = bundle(); ((ObjectNode)b.at("/entry/1/resource")).put("status", "fulfilled");
        assertFalse(validator.validate(b).valid());
    }
    @Test void unknownProfileIsIncompleteRatherThanSuccess() {
        var b = bundle(); ((ArrayNode)b.at("/entry/1/resource/meta/profile")).add("http://invalid.local/unknown-profile");
        var result = validator.validate(b); assertEquals(RiraValidationResult.Status.INCOMPLETE, result.status());
        assertTrue(result.messages().stream().anyMatch(m -> m.code().equals("PROFILE_UNAVAILABLE")));
    }
    @Test void missingPackagesCannotBecomeSuccess() {
        ObjectProvider<RiraValidationConfig.Engine> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenThrow(new IllegalStateException("missing package"));
        var result = new RiraBundleValidator(provider).validate(bundle());
        assertEquals(RiraValidationResult.Status.INCOMPLETE, result.status());
        assertFalse(result.valid());
    }
}
