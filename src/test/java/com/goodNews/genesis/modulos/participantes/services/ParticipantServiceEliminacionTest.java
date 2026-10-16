package com.goodNews.genesis.modulos.participantes.services;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.core.multitenancy.TenantMigrationService;
import com.goodNews.genesis.core.security.SecurityHelper;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.formularios.repositories.FormularioCampoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.viajes.services.ViajeService;
import com.goodNews.genesis.shared.services.CatalogoService;

@ExtendWith(MockitoExtension.class)
class ParticipantServiceEliminacionTest {

    @Mock ParticipantRepository participantRepository;
    @Mock ViajeService viajeService;
    @Mock SecurityHelper securityHelper;
    @Mock ApplicationEventPublisher applicationEventPublisher;
    @Mock EventoRepository eventoRepository;
    @Mock FormularioCampoRepository formularioCampoRepository;
    @Mock ParticipantStateContextService participantStateContextService;
    @Mock CatalogoService catalogoService;
    @Mock TenantMigrationService tenantMigrationService;

    private ParticipantService service;

    @BeforeEach
    void setUp() {
        service = new ParticipantService(participantRepository, viajeService, securityHelper,
                applicationEventPublisher, eventoRepository, formularioCampoRepository,
                participantStateContextService, catalogoService, tenantMigrationService);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void rechazaEliminarFueraDeUnTenantDeEvento() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);

        assertThrows(BadRequestException.class,
                () -> service.eliminarParticipante(UUID.randomUUID()));
    }

    @Test
    void rechazaParticipanteConDependenciasProtegidas() {
        UUID id = UUID.randomUUID();
        TenantContext.setCurrentTenant("evento-tenant");
        when(eventoRepository.findByTenantId("evento-tenant"))
                .thenReturn(Optional.of(new com.goodNews.genesis.modulos.eventos.entities.EventoEntity()));
        when(participantRepository.findById(id)).thenReturn(Optional.of(new ParticipantsEntity()));
        when(participantRepository.existsAsGroupMaster(id)).thenReturn(false);
        when(participantRepository.existsWithPaidTransactions(id)).thenReturn(true);

        assertThrows(BadRequestException.class, () -> service.eliminarParticipante(id));
    }

    @Test
    void marcaEliminacionSinBorrarFisicamente() {
        UUID id = UUID.randomUUID();
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(id);
        TenantContext.setCurrentTenant("evento-tenant");
        when(eventoRepository.findByTenantId("evento-tenant"))
                .thenReturn(Optional.of(new com.goodNews.genesis.modulos.eventos.entities.EventoEntity()));
        when(participantRepository.findById(id)).thenReturn(Optional.of(participante));
        when(participantRepository.existsAsGroupMaster(id)).thenReturn(false);
        when(participantRepository.existsWithPaidTransactions(id)).thenReturn(false);

        service.eliminarParticipante(id);

        assertNotNull(participante.getDeletedAt());
        verify(participantRepository).save(participante);
        verify(participantRepository, never()).delete(participante);
    }
}
