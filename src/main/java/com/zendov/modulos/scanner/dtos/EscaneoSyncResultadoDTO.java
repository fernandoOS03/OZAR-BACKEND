package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

public record EscaneoSyncResultadoDTO(
                String idParticipante,
                UUID beneficioId,
                boolean validado,
                EscaneoSyncEstado estado,
                Long timestampValidado,
                String staffOriginalNombre,
                String mensaje) {

        public EscaneoSyncResultadoDTO(
                        String idParticipante,
                        boolean validado,
                        Long timestampValidado,
                        String mensaje) {
                this(
                                idParticipante,
                                null,
                                validado,
                                validado ? EscaneoSyncEstado.CONFIRMADO : EscaneoSyncEstado.RECHAZADO,
                                timestampValidado,
                                null,
                                mensaje);
        }
}
