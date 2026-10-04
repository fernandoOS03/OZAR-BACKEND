package com.goodNews.genesis.modulos.participantes.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ParticipanteAdminDTO(
                UUID id,
                Map<String, Object> respuestasDinamicas,
                String estadoGeneral,
                String estadoPago,
                String estadoTransporte,
                String estadoGrupo,
                String estadoHospedaje,
                LocalDateTime fechaRegistro,
                ViajeResumenDTO viaje,
                PagoResumenDTO pago,
                GrupoResumenDTO grupo,
                HospedajeResumenDTO hospedaje) {

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record ViajeResumenDTO(
                        String tipoTransporte,
                        String empresaTransporte,
                        String nroVuelo,
                        String lugarLlegada,
                        LocalDateTime fechaLlegada,
                        LocalDateTime fechaIda) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record PagoResumenDTO(
                        UUID cuentaId,
                        BigDecimal totalAbonado,
                        BigDecimal tarifaCongelada,
                        String cuentaMoneda,
                        List<TransaccionResumenDTO> transacciones) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record TransaccionResumenDTO(
                        UUID id,
                        BigDecimal monto,
                        String codigoMoneda,
                        String metodoPago,
                        String entidadFinanciera,
                        String numeroOperacion,
                        LocalDateTime fechaRegistro) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record GrupoResumenDTO(
                        UUID grupoId,
                        String grupoNombre) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record HospedajeResumenDTO(
                        UUID habitacionId,
                        String habitacionNumero) {
        }

        public ParticipanteAdminDTO(ParticipantsEntity entity) {
                this(
                                entity.getId(),
                                entity.getRespuestasDinamicas(),
                                entity.getEstadoGeneral() != null ? entity.getEstadoGeneral().name() : null,
                                entity.getEstadoPago() != null ? entity.getEstadoPago().name() : null,
                                entity.getEstadoTransporte() != null ? entity.getEstadoTransporte().name() : null,
                                entity.getEstadoGrupo() != null ? entity.getEstadoGrupo().name() : null,
                                entity.getEstadoHospedaje() != null ? entity.getEstadoHospedaje().name() : null,
                                entity.getFechaRegistro(),
                                entity.getTravelInformation() != null ? new ViajeResumenDTO(
                                                entity.getTravelInformation().getTipoTransporte() != null
                                                                ? entity.getTravelInformation().getTipoTransporte()
                                                                                .name()
                                                                : null,
                                                entity.getTravelInformation().getEmpresaTransporte(),
                                                entity.getTravelInformation().getNroVuelo(),
                                                entity.getTravelInformation().getLugarLlegada(),
                                                entity.getTravelInformation().getFechaLlegada(),
                                                entity.getTravelInformation().getFechaIda()) : null,
                                entity.getAccountPay() != null ? new PagoResumenDTO(
                                                entity.getAccountPay().getId(),
                                                entity.getAccountPay().getTotalAbonado() != null
                                                                ? entity.getAccountPay().getTotalAbonado()
                                                                : BigDecimal.ZERO,
                                                entity.getAccountPay().getTarifaCongelada() != null
                                                                ? entity.getAccountPay().getTarifaCongelada()
                                                                : BigDecimal.ZERO,
                                                entity.getAccountPay().getCodigoMoneda() != null
                                                                ? entity.getAccountPay().getCodigoMoneda().name()
                                                                : null,
                                                entity.getAccountPay().getTransacciones() != null
                                                                ? entity.getAccountPay().getTransacciones().stream()
                                                                        .map(t -> new TransaccionResumenDTO(
                                                                                t.getId(),
                                                                                t.getMonto(),
                                                                                t.getCodigoMoneda(),
                                                                                t.getMetodoPago() != null ? t.getMetodoPago().name() : null,
                                                                                t.getEntidadFinanciera(),
                                                                                t.getNumeroOperacion(),
                                                                                t.getFechaRegistro()
                                                                        )).toList()
                                                                : java.util.Collections.emptyList())
                                                : null,
                                entity.getGrupo() != null ? new GrupoResumenDTO(
                                                entity.getGrupo().getId(),
                                                entity.getGrupo().getNombre()) : null,
                                entity.getHabitacion() != null ? new HospedajeResumenDTO(
                                                entity.getHabitacion().getId(),
                                                entity.getHabitacion().getNumero()) : null);
        }
}
