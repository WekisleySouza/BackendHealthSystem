package com.project.healthsystem.service;

import com.project.healthsystem.controller.mappers.*;
import com.project.healthsystem.exceptions.*;
import com.project.healthsystem.model.*;
import com.project.healthsystem.model.datasus_data.cnes.*;
import com.project.healthsystem.model.datasus_data.sigtap.SigtapProcedure;
import com.project.healthsystem.repository.*;
import com.project.healthsystem.repository.datasus.*;
import com.project.healthsystem.security.JwtTokenProvider;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogImportTest {
    private final CnesEstabilishmentsRepository units = mock(CnesEstabilishmentsRepository.class);
    private final InstituitionRepository institutions = mock(InstituitionRepository.class);
    private final InstituitionService institutionService = new InstituitionService(units, institutions,
        null, Mappers.getMapper(InstituitionMapper.class));
    private final SigtapProcedureRepository sigtap = mock(SigtapProcedureRepository.class);
    private final ServiceTypeRepository services = mock(ServiceTypeRepository.class);
    private final JwtTokenProvider jwt = mock(JwtTokenProvider.class);
    private final ServiceTypeService procedureService = new ServiceTypeService(sigtap, services, null,
        Mappers.getMapper(ServiceTypeMapper.class), jwt, null);

    @Test
    void reimportOfInstitutionKeepsLocalIdAndLocalFields() {
        var source = new Estabilishment();
        source.setCnesCode("0123456");
        source.setLegalName("Secretaria");
        when(units.findById(8L)).thenReturn(Optional.of(source));
        var local = new Instituition();
        local.setId(24);
        local.setPhone("1234");
        when(institutions.findTop2ByCnes("0123456")).thenReturn(List.of(local));
        when(institutions.save(local)).thenReturn(local);
        var result = institutionService.importFromCnes(8);
        assertFalse(result.created());
        assertEquals(24, result.record().getId());
        assertEquals("Secretaria", local.getName());
        assertEquals("1234", local.getPhone());
        verify(institutions).lockImportKey("Instituition:0123456");
    }

    @Test
    void ambiguousInstitutionAndMissingSourceDoNotSave() {
        assertThrows(NotFoundException.class, () -> institutionService.importFromCnes(9));
        var source = new Estabilishment();
        source.setCnesCode("0123456");
        when(units.findById(8L)).thenReturn(Optional.of(source));
        when(institutions.findTop2ByCnes("0123456")).thenReturn(List.of(new Instituition(), new Instituition()));
        assertThrows(DuplicatedRegisterException.class, () -> institutionService.importFromCnes(8));
        verify(institutions, never()).save(any());
    }

    @Test
    void professionalUpdatesSamePersonAndAcceptsCatalogCbo() {
        var sourceRepository = mock(CnesProfessionalsRepository.class);
        var repository = mock(ProfessionalRepository.class);
        var people = mock(PersonService.class);
        var service = new ProfessionalService(sourceRepository, repository, null,
            Mappers.getMapper(ProfessionalMapper.class), null, people, null, jwt);
        var source = new CnesProfessional();
        source.setCns("012345678901234");
        source.setCbo("2231F9");
        source.setName("Nome atualizado");
        when(sourceRepository.findById(11L)).thenReturn(Optional.of(source));
        var person = new Person();
        person.setId(15);
        person.setCpf("01234567890");
        var local = new Professional();
        local.setId(37);
        local.setPerson(person);
        when(repository.findTop2ByCns(source.getCns())).thenReturn(List.of(local));
        when(people.save(person)).thenReturn(person);
        when(repository.save(local)).thenReturn(local);
        var result = service.importFromCnes(11, "token");
        assertFalse(result.created());
        assertEquals(37, result.record().getId());
        assertEquals("2231F9", local.getCbo());
        assertSame(person, local.getPerson());
        assertEquals(15, person.getId());
        assertEquals("01234567890", person.getCpf());
        assertEquals("Nome atualizado", person.getName());
    }

    @Test
    void procedureCanBeCreatedThenRetypedKeepingIdAndPrice() {
        var source = new SigtapProcedure();
        source.setName("Procedimento de teste");
        source.setCode("0102030405");
        when(sigtap.findById(81L)).thenReturn(Optional.of(source));
        var stored = new java.util.ArrayList<ServiceType>();
        when(services.findTop2BySigtapCode(source.getCode())).thenAnswer(i -> List.copyOf(stored));
        when(services.save(any(ServiceType.class))).thenAnswer(i -> {
            ServiceType row = i.getArgument(0);
            if (stored.isEmpty()) {
                row.setId(19);
                stored.add(row);
            }
            return row;
        });
        var first = procedureService.importFromSigtap(81, "Exame", "token");
        assertTrue(first.created());
        assertEquals(ServiceTypes.EXAM, stored.get(0).getType());
        assertNull(stored.get(0).getValue());
        stored.get(0).setValue(BigDecimal.TEN);
        var second = procedureService.importFromSigtap(81, "Especialidade", "token");
        assertFalse(second.created());
        assertEquals(19, second.record().getId());
        assertEquals(ServiceTypes.SPECIALTY, stored.get(0).getType());
        assertEquals(BigDecimal.TEN, stored.get(0).getValue());
    }

    @Test
    void procedureRequiresOneOfTheTwoTypes() {
        assertThrows(InvalidDataException.class, () -> procedureService.importFromSigtap(1, null, "token"));
        assertThrows(InvalidDataException.class, () -> procedureService.importFromSigtap(1, "Outro", "token"));
        verifyNoInteractions(sigtap, services);
    }
}
