package com.zendov.modulos.participantes.dtos;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.entities.HotelEntity;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.enums.MonedasEnum;

class ParticipanteAdminDTOTest {

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void serializacionParticipanteAdminDTO_contieneTodosLosCamposRequeridos() throws Exception {
        UUID partId = UUID.randomUUID();
        UUID cuentaId = UUID.randomUUID();
        UUID hotelId = UUID.randomUUID();
        UUID habId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();
        UUID maestroId = UUID.randomUUID();

        HotelEntity hotel = new HotelEntity();
        hotel.setId(hotelId);
        hotel.setNombre("Grand Hotel");

        HabitacionEntity habitacion = new HabitacionEntity();
        habitacion.setId(habId);
        habitacion.setNumero("302");
        habitacion.setHotel(hotel);

        ParticipantsEntity maestro = new ParticipantsEntity();
        maestro.setId(maestroId);
        maestro.setRespuestasDinamicas(Map.of("nombres", "Juan", "apellidos", "Perez"));

        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Alfa");
        grupo.setMaestro(maestro);

        TravelInformationEntity viaje = new TravelInformationEntity();
        viaje.setId(UUID.randomUUID());
        viaje.setTipoTransporte(MedTransporteEnum.AEREO);
        viaje.setEmpresaTransporte("Iberia");
        viaje.setNroVuelo("IB6830");
        viaje.setLugarLlegada("Terminal 2");
        viaje.setFechaLlegada(LocalDateTime.of(2026, 11, 10, 15, 30));
        viaje.setFechaIda(LocalDateTime.of(2026, 11, 15, 18, 0));

        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(cuentaId);
        cuenta.setTarifaEstimada(BigDecimal.valueOf(200.00));
        cuenta.setTarifaCongelada(BigDecimal.valueOf(200.00));
        cuenta.setTotalAbonado(BigDecimal.valueOf(50.00));
        cuenta.setCodigoMoneda(MonedasEnum.USD);
        cuenta.setEstado(EstadoPagoEnum.PARCIAL);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(partId);
        participante.setCodigoViaje("ABC12");
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        participante.setEstadoPago(EstadoPagoEnum.PARCIAL);
        participante.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);
        participante.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        participante.setFechaRegistro(LocalDateTime.of(2026, 10, 1, 10, 0));
        participante.setTravelInformation(viaje);
        participante.setAccountPay(cuenta);
        participante.setGrupo(grupo);
        participante.setHabitacion(habitacion);

        ParticipanteAdminDTO dto = new ParticipanteAdminDTO(participante);

        // Validaciones directas del DTO
        assertEquals("ABC12", dto.codigoViaje());
        assertEquals("PARCIAL", dto.estadoPago());
        assertEquals("ASIGNADO", dto.estadoTransporte());
        assertEquals("ASIGNADO", dto.estadoGrupo());
        assertEquals("ASIGNADO", dto.estadoHospedaje());

        // Pagos
        assertNotNull(dto.pago());
        assertEquals(cuentaId, dto.pago().cuentaId());
        assertEquals(BigDecimal.valueOf(200.00), dto.pago().tarifaCongelada());
        assertEquals(BigDecimal.valueOf(50.00), dto.pago().totalAbonado());
        assertEquals(BigDecimal.valueOf(150.00), dto.pago().saldoPendiente());
        assertEquals("USD", dto.pago().cuentaMoneda());
        assertEquals("PARCIAL", dto.pago().estadoPago());

        // Viajes
        assertNotNull(dto.viaje());
        assertEquals("ABC12", dto.viaje().codigoViaje());
        assertEquals("AEREO", dto.viaje().tipoTransporte());
        assertEquals("Iberia", dto.viaje().empresaTransporte());
        assertEquals("IB6830", dto.viaje().nroVuelo());

        // Hospedaje
        assertNotNull(dto.hospedaje());
        assertEquals(hotelId, dto.hospedaje().hotelId());
        assertEquals("Grand Hotel", dto.hospedaje().hotelNombre());
        assertEquals(habId, dto.hospedaje().habitacionId());
        assertEquals("302", dto.hospedaje().habitacionNumero());

        // Grupos
        assertNotNull(dto.grupo());
        assertEquals(grupoId, dto.grupo().grupoId());
        assertEquals("Grupo Alfa", dto.grupo().grupoNombre());
        assertEquals("Juan Perez", dto.grupo().maestroNombre());
        assertEquals("Juan Perez", dto.grupo().liderNombre());

        // Validaciones de serialización JSON completa
        String json = objectMapper.writeValueAsString(dto);
        JsonNode root = objectMapper.readTree(json);

        // Verificar que en JSON existan tanto los anidados como los campos en primer
        // nivel
        assertEquals("ABC12", root.get("codigoViaje").asText());
        assertEquals(cuentaId.toString(), root.get("cuentaId").asText());
        assertEquals(150.00, root.get("saldoPendiente").asDouble());
        assertEquals(hotelId.toString(), root.get("hotelId").asText());
        assertEquals("Grand Hotel", root.get("hotelNombre").asText());
        assertEquals("302", root.get("habitacionNumero").asText());
        assertEquals("Grupo Alfa", root.get("grupoNombre").asText());
        assertEquals("Juan Perez", root.get("maestroNombre").asText());

        // Y en los objetos anidados
        assertEquals("Grand Hotel", root.get("hospedaje").get("hotelNombre").asText());
        assertEquals("Juan Perez", root.get("grupo").get("maestroNombre").asText());
        assertEquals(150.00, root.get("pago").get("saldoPendiente").asDouble());
    }

    @Test
    void noAccedeAlHistorialDeTransaccionesAlConstruirResumen() {
        AccountPayEntity cuenta = spy(new AccountPayEntity());
        cuenta.setTotalAbonado(BigDecimal.ZERO);
        cuenta.setTarifaEstimada(BigDecimal.valueOf(100));

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setAccountPay(cuenta);

        new ParticipanteAdminDTO(participante);

        verify(cuenta, never()).getTransacciones();
    }
}
