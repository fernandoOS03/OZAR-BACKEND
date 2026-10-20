package com.zendov.modulos.participantes.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;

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
                String codigoViaje,
                ViajeResumenDTO viaje,
                PagoResumenDTO pago,
                GrupoResumenDTO grupo,
                HospedajeResumenDTO hospedaje) {

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record ViajeResumenDTO(
                        String codigoViaje,
                        String estadoTransporte,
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
                        BigDecimal tarifaEstimada,
                        BigDecimal saldoPendiente,
                        String cuentaMoneda,
                        String estadoPago,
                        String tarifaNombre,
                        Map<String, BigDecimal> preciosEstimados,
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
                        String grupoNombre,
                        String maestroNombre,
                        String liderNombre,
                        String estadoGrupo) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record HospedajeResumenDTO(
                        UUID hotelId,
                        String hotelNombre,
                        UUID habitacionId,
                        String habitacionNumero,
                        String estadoHospedaje) {
        }

        // --- Backwards-compatible flattened top-level property accessors for frontend
        // ---

        @JsonProperty("cuentaId")
        public UUID cuentaId() {
                return pago != null ? pago.cuentaId() : null;
        }

        @JsonProperty("tarifaEstimada")
        public BigDecimal tarifaEstimada() {
                return pago != null ? pago.tarifaEstimada() : null;
        }

        @JsonProperty("tarifaCongelada")
        public BigDecimal tarifaCongelada() {
                return pago != null ? pago.tarifaCongelada() : null;
        }

        @JsonProperty("totalAbonado")
        public BigDecimal totalAbonado() {
                return pago != null ? pago.totalAbonado() : BigDecimal.ZERO;
        }

        @JsonProperty("saldoPendiente")
        public BigDecimal saldoPendiente() {
                return pago != null ? pago.saldoPendiente() : BigDecimal.ZERO;
        }

        @JsonProperty("cuentaMoneda")
        public String cuentaMoneda() {
                return pago != null ? pago.cuentaMoneda() : null;
        }

        @JsonProperty("hotelId")
        public UUID hotelId() {
                return hospedaje != null ? hospedaje.hotelId() : null;
        }

        @JsonProperty("hotelNombre")
        public String hotelNombre() {
                return hospedaje != null ? hospedaje.hotelNombre() : null;
        }

        @JsonProperty("habitacionId")
        public UUID habitacionId() {
                return hospedaje != null ? hospedaje.habitacionId() : null;
        }

        @JsonProperty("habitacionNumero")
        public String habitacionNumero() {
                return hospedaje != null ? hospedaje.habitacionNumero() : null;
        }

        @JsonProperty("grupoId")
        public UUID grupoId() {
                return grupo != null ? grupo.grupoId() : null;
        }

        @JsonProperty("grupoNombre")
        public String grupoNombre() {
                return grupo != null ? grupo.grupoNombre() : null;
        }

        @JsonProperty("maestroNombre")
        public String maestroNombre() {
                return grupo != null ? grupo.maestroNombre() : null;
        }

        @JsonProperty("liderNombre")
        public String liderNombre() {
                return grupo != null ? grupo.liderNombre() : null;
        }

        @JsonProperty("tipoTransporte")
        public String tipoTransporte() {
                return viaje != null ? viaje.tipoTransporte() : null;
        }

        @JsonProperty("empresaTransporte")
        public String empresaTransporte() {
                return viaje != null ? viaje.empresaTransporte() : null;
        }

        @JsonProperty("nroVuelo")
        public String nroVuelo() {
                return viaje != null ? viaje.nroVuelo() : null;
        }

        @JsonProperty("lugarLlegada")
        public String lugarLlegada() {
                return viaje != null ? viaje.lugarLlegada() : null;
        }

        @JsonProperty("fechaLlegada")
        public LocalDateTime fechaLlegada() {
                return viaje != null ? viaje.fechaLlegada() : null;
        }

        @JsonProperty("fechaIda")
        public LocalDateTime fechaIda() {
                return viaje != null ? viaje.fechaIda() : null;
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
                                entity.getCodigoViaje(),
                                construirViajeDTO(entity),
                                construirPagoDTO(entity),
                                construirGrupoDTO(entity),
                                construirHospedajeDTO(entity));
        }

        private static ViajeResumenDTO construirViajeDTO(ParticipantsEntity entity) {
                if (entity.getTravelInformation() != null) {
                        return new ViajeResumenDTO(
                                        entity.getCodigoViaje(),
                                        entity.getEstadoTransporte() != null ? entity.getEstadoTransporte().name()
                                                        : null,
                                        entity.getTravelInformation().getTipoTransporte() != null
                                                        ? entity.getTravelInformation().getTipoTransporte().name()
                                                        : null,
                                        entity.getTravelInformation().getEmpresaTransporte(),
                                        entity.getTravelInformation().getNroVuelo(),
                                        entity.getTravelInformation().getLugarLlegada(),
                                        entity.getTravelInformation().getFechaLlegada(),
                                        entity.getTravelInformation().getFechaIda());
                }
                if (entity.getCodigoViaje() != null || entity.getEstadoTransporte() != null) {
                        return new ViajeResumenDTO(
                                        entity.getCodigoViaje(),
                                        entity.getEstadoTransporte() != null ? entity.getEstadoTransporte().name()
                                                        : null,
                                        null, null, null, null, null, null);
                }
                return null;
        }

        private static PagoResumenDTO construirPagoDTO(ParticipantsEntity entity) {
                if (entity.getAccountPay() == null) {
                        return null;
                }
                var account = entity.getAccountPay();
                UUID cuentaId = account.getId();
                BigDecimal totalAbonado = account.getTotalAbonado() != null
                                ? account.getTotalAbonado()
                                : BigDecimal.ZERO;
                BigDecimal tarifaCongelada = account.getTarifaCongelada();
                BigDecimal tarifaEstimada = account.getTarifaEstimada();
                String cuentaMoneda = account.getCodigoMoneda() != null
                                ? account.getCodigoMoneda().name()
                                : "USD";
                String estadoPago = account.getEstado() != null
                                ? account.getEstado().name()
                                : (entity.getEstadoPago() != null ? entity.getEstadoPago().name() : "PENDIENTE");
                BigDecimal saldoPendiente = account.getSaldoPendiente();

                List<TransaccionResumenDTO> transacciones = java.util.Collections.emptyList();
                if (account.getTransacciones() != null) {
                        transacciones = account.getTransacciones().stream()
                                        .map(t -> new TransaccionResumenDTO(
                                                        t.getId(),
                                                        t.getMonto(),
                                                        t.getCodigoMoneda(),
                                                        t.getMetodoPago() != null ? t.getMetodoPago().name() : null,
                                                        t.getEntidadFinanciera(),
                                                        t.getNumeroOperacion(),
                                                        t.getFechaRegistro()))
                                        .toList();
                }

                return new PagoResumenDTO(
                                cuentaId,
                                totalAbonado,
                                tarifaCongelada,
                                tarifaEstimada,
                                saldoPendiente,
                                cuentaMoneda,
                                estadoPago,
                                null,
                                null,
                                transacciones);
        }

        private static GrupoResumenDTO construirGrupoDTO(ParticipantsEntity entity) {
                if (entity.getGrupo() == null) {
                        return null;
                }
                String maestroNom = entity.getGrupo().getMaestro() != null
                                ? entity.getGrupo().getMaestro().getNombreCompleto()
                                : null;
                return new GrupoResumenDTO(
                                entity.getGrupo().getId(),
                                entity.getGrupo().getNombre(),
                                maestroNom,
                                maestroNom,
                                entity.getEstadoGrupo() != null ? entity.getEstadoGrupo().name() : null);
        }

        private static HospedajeResumenDTO construirHospedajeDTO(ParticipantsEntity entity) {
                if (entity.getHabitacion() == null) {
                        return null;
                }
                UUID hotelId = entity.getHabitacion().getHotel() != null
                                ? entity.getHabitacion().getHotel().getId()
                                : null;
                String hotelNombre = entity.getHabitacion().getHotel() != null
                                ? entity.getHabitacion().getHotel().getNombre()
                                : null;
                return new HospedajeResumenDTO(
                                hotelId,
                                hotelNombre,
                                entity.getHabitacion().getId(),
                                entity.getHabitacion().getNumero(),
                                entity.getEstadoHospedaje() != null ? entity.getEstadoHospedaje().name() : null);
        }
}
