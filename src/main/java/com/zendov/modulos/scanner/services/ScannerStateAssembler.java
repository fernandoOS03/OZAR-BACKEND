package com.zendov.modulos.scanner.services;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.zendov.modulos.scanner.dtos.BeneficioEstadoDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;

/**
 * Shared mapping for participant benefit state so history and scanner sync
 * expose the same snapshot without coupling staff routes to admin services.
 */
final class ScannerStateAssembler {

    private ScannerStateAssembler() {
    }

    static Map<UUID, Map<UUID, EscaneoEntity>> indexByParticipantAndBenefit(List<EscaneoEntity> escaneos) {
        Map<UUID, Map<UUID, EscaneoEntity>> index = new HashMap<>();
        for (EscaneoEntity escaneo : escaneos) {
            if (escaneo.getParticipante() == null || escaneo.getBeneficio() == null) {
                continue;
            }
            index.computeIfAbsent(escaneo.getParticipante().getId(), ignored -> new HashMap<>())
                    .put(escaneo.getBeneficio().getId(), escaneo);
        }
        return index;
    }

    static List<BeneficioEstadoDTO> buildBeneficioEstados(
            List<BeneficioEntity> beneficios,
            Map<UUID, EscaneoEntity> escaneosPorBeneficio) {
        List<BeneficioEstadoDTO> estados = new ArrayList<>(beneficios.size());
        for (BeneficioEntity beneficio : beneficios) {
            EscaneoEntity escaneo = escaneosPorBeneficio.get(beneficio.getId());
            boolean entregado = escaneo != null && Boolean.TRUE.equals(escaneo.getEstado());
            estados.add(new BeneficioEstadoDTO(
                    beneficio.getId(),
                    beneficio.getNombre(),
                    beneficio.getOrden(),
                    entregado,
                    escaneo != null ? escaneo.getFechaEscaneo() : null,
                    escaneo != null ? toEpochMillis(escaneo.getFechaEscaneo()) : null,
                    escaneo != null && escaneo.getStaff() != null ? escaneo.getStaff().getId() : null,
                    escaneo != null && escaneo.getStaff() != null ? escaneo.getStaff().getNombreCompleto() : null,
                    escaneo != null ? escaneo.getDeviceId() : null));
        }
        return estados;
    }

    static Long toEpochMillis(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
