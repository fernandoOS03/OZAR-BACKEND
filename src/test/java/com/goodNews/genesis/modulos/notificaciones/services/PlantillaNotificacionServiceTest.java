package com.goodNews.genesis.modulos.notificaciones.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.goodNews.genesis.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.goodNews.genesis.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.goodNews.genesis.modulos.notificaciones.model.NotificacionContexto;
import com.goodNews.genesis.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.goodNews.genesis.modulos.notificaciones.services.canales.NotificacionCanalSender;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

@ExtendWith(MockitoExtension.class)
class PlantillaNotificacionServiceTest {

    @Mock
    private PlantillaNotificacionRepository repository;

    @Mock
    private NotificacionCanalSender emailSender;

    @Mock
    private NotificacionCanalSender whatsAppSender;

    private PlantillaNotificacionService service;

    @BeforeEach
    void setUp() {
        when(emailSender.getCanal()).thenReturn(CanalNotificacionEnum.EMAIL);
        when(whatsAppSender.getCanal()).thenReturn(CanalNotificacionEnum.WHATSAPP);

        service = new PlantillaNotificacionService(repository, List.of(emailSender, whatsAppSender));
    }

    @Test
    void testCrearPlantilla() {
        PlantillaNotificacionRequestDTO req = PlantillaNotificacionRequestDTO.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Bienvenido")
                .cuerpo("<p>Hola</p>")
                .adjuntarBoleto(true)
                .incluirEnlaceBoleto(true)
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
    }

    @Test
    void testResolverYEnviarMulticanal() {
        UUID participanteId = UUID.randomUUID();
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);

        EventoEntity evento = new EventoEntity();
        evento.setNombre("Conferencia 2026");

        PlantillaNotificacionEntity plantillaEmail = PlantillaNotificacionEntity.builder()
                .id(UUID.randomUUID())
                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Confirmado")
                .cuerpo("<p>Tu asistencia está confirmada</p>")
                .build();

        PlantillaNotificacionEntity plantillaWA = PlantillaNotificacionEntity.builder()
                .id(UUID.randomUUID())
                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                .canalNotificacion(CanalNotificacionEnum.WHATSAPP)
                .activa(true)
                .asunto(null)
                .cuerpo("Tu asistencia está confirmada!")
                .build();

        when(repository.findByTipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL))
                .thenReturn(List.of(plantillaEmail, plantillaWA));

        service.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);

        verify(emailSender).enviar(any(NotificacionContexto.class));
        verify(whatsAppSender).enviar(any(NotificacionContexto.class));
    }
}
