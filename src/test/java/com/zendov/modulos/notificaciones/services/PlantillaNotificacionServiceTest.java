package com.zendov.modulos.notificaciones.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

@ExtendWith(MockitoExtension.class)
class PlantillaNotificacionServiceTest {

    @Mock
    private PlantillaNotificacionRepository repository;

    @Mock
    private NotificacionDispatcherService dispatcherService;

    private PlantillaNotificacionService service;

    @BeforeEach
    void setUp() {
        service = new PlantillaNotificacionService(repository, dispatcherService);
    }

    @Test
    void testCrearPlantillaConSanitizacion() {
        String xssPayload = "<h1>Bienvenido {{nombres}}</h1><script>alert('xss')</script><img src='x' onerror='alert(1)' />";
        PlantillaNotificacionRequestDTO req = PlantillaNotificacionRequestDTO.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Bienvenido")
                .cuerpoHtml(xssPayload)
                .adjuntarBoleto(true)
                .build();

        UUID id = UUID.randomUUID();
        when(repository.save(any(PlantillaNotificacionEntity.class))).thenAnswer(inv -> {
            PlantillaNotificacionEntity e = inv.getArgument(0);
            e.setId(id);
            return e;
        });

        PlantillaNotificacionResponseDTO res = service.crear(req);
        assertNotNull(res);
        assertEquals(id, res.getId());
        assertEquals(TipoDisparadorEnum.REGISTRO_INICIAL, res.getTipoDisparador());
        assertEquals(CanalNotificacionEnum.EMAIL, res.getCanalNotificacion());
        assertTrue(res.getAdjuntarBoleto());

        // Verificar que el script y el onerror fueron completamente sanitizados
        assertFalse(res.getCuerpoHtml().contains("<script>"));
        assertFalse(res.getCuerpoHtml().contains("onerror"));
        assertTrue(res.getCuerpoHtml().contains("<h1>Bienvenido {{nombres}}</h1>"));
    }

    @Test
    void testResolverYEnviarDelegaADispatcher() {
        UUID participanteId = UUID.randomUUID();
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);

        EventoEntity evento = new EventoEntity();
        evento.setNombre("Conferencia 2026");

        service.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);

        verify(dispatcherService).despacharIndividual(participante, evento, TipoDisparadorEnum.CONFIRMACION_FINAL);
    }
}
