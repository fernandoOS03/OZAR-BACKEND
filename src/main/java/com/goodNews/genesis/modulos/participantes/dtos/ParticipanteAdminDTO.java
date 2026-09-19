package com.goodNews.genesis.modulos.participantes.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;

public record ParticipanteAdminDTO(
                UUID id,
                String nombres,
                String apellidos,
                String email,
                String pais,
                String telefono,
                String tipoDocumento,
                String nroDocumento,
                String genero,
                Map<String, Object> respuestasDinamicas,
                String estadoPago,
                String estadoTransporte,
                String estadoGrupo,
                String estadoHospedaje,
                String estadoGeneral,
                LocalDateTime fechaRegistro,
                String tipoTransporte,
                String empresaTransporte,
                String nroVuelo,
                String lugarLlegada,
                LocalDateTime fechaLlegada,
                LocalDateTime fechaIda,
                UUID cuentaId,
                BigDecimal totalAbonado,
                BigDecimal tarifaCongelada,
                String cuentaMoneda,
                UUID grupoId,
                String grupoNombre,
                UUID habitacionId,
                String habitacionNumero) {

        public ParticipanteAdminDTO(ParticipantsEntity entity) {
                this(
                        entity.getId(),
                        entity.getNombres(),
                        entity.getApellidos(),
                        entity.getEmail(),
                        entity.getPais(),
                        entity.getTelefono(),
                        entity.getTipoDocumento(),
                        entity.getIdentificador(),
                        entity.getGenero(),
                        entity.getRespuestasDinamicas(),
                        entity.getEstadoPago() != null ? entity.getEstadoPago().name() : null,
                        entity.getEstadoTransporte() != null ? entity.getEstadoTransporte().name() : null,
                        entity.getEstadoGrupo() != null ? entity.getEstadoGrupo().name() : null,
                        entity.getEstadoHospedaje() != null ? entity.getEstadoHospedaje().name() : null,
                        entity.getEstadoGeneral() != null ? entity.getEstadoGeneral().name() : null,
                        entity.getFechaRegistro(),
                        entity.getTravelInformation() != null && entity.getTravelInformation().getTipoTransporte() != null ? entity.getTravelInformation().getTipoTransporte().name(): null,
                        entity.getTravelInformation() != null ? entity.getTravelInformation().getEmpresaTransporte() : null,
                        entity.getTravelInformation() != null ? entity.getTravelInformation().getNroVuelo(): null,
                        entity.getTravelInformation() != null ? entity.getTravelInformation().getLugarLlegada(): null,
                        entity.getTravelInformation() != null ? entity.getTravelInformation().getFechaLlegada(): null,
                        entity.getTravelInformation() != null ? entity.getTravelInformation().getFechaIda(): null,
                        entity.getAccountPay() != null ? entity.getAccountPay().getId() : null,
                        (entity.getAccountPay() != null && entity.getAccountPay().getTotalAbonado() != null) ? entity.getAccountPay().getTotalAbonado() : BigDecimal.ZERO,
                        (entity.getAccountPay() != null && entity.getAccountPay().getTarifaCongelada() != null) ? entity.getAccountPay().getTarifaCongelada() : BigDecimal.ZERO,
                        (entity.getAccountPay() != null && entity.getAccountPay().getCodigoMoneda() != null) ? entity.getAccountPay().getCodigoMoneda().name() : null,
                        entity.getGrupo() != null ? entity.getGrupo().getId() : null,
                        entity.getGrupo() != null ? entity.getGrupo().getNombre() : null,
                        entity.getHabitacion() != null ? entity.getHabitacion().getId() : null,
                        entity.getHabitacion() != null ? entity.getHabitacion().getNumero() : null);
        }
}
