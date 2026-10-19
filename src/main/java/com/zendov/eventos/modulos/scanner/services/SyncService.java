package com.zendov.eventos.modulos.scanner.services;

import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.core.multitenancy.TenantRunner;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.eventos.modulos.scanner.dtos.*;
import com.zendov.eventos.modulos.scanner.entities.BeneficioEntity;
import com.zendov.eventos.modulos.scanner.entities.EscaneoEntity;
import com.zendov.eventos.modulos.scanner.entities.StaffEntity;
import com.zendov.eventos.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.eventos.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.eventos.modulos.scanner.repositories.StaffRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Slf4j
@Service
public class SyncService {

    private final BeneficioRepository beneficioRepository;
    private final EscaneoRepository escaneoRepository;
    private final ParticipantRepository participantRepository;
    private final StaffRepository staffRepository;
    private final EventoRepository eventoRepository;
    private final TenantRunner tenantRunner;

    public SyncService(
            BeneficioRepository beneficioRepository,
            EscaneoRepository escaneoRepository,
            ParticipantRepository participantRepository,
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            TenantRunner tenantRunner
    ) {
        this.beneficioRepository = beneficioRepository;
        this.escaneoRepository = escaneoRepository;
        this.participantRepository = participantRepository;
        this.staffRepository = staffRepository;
        this.eventoRepository = eventoRepository;
        this.tenantRunner = tenantRunner;
    }

    /**
     * Procesa un lote de escaneos recibidos desde un dispositivo móvil offline.
     * Ejecuta dentro del TenantContext con resolución de conflictos idempotente (menor timestamp gana).
     */
    @Transactional
    public SyncUploadResponseDTO procesarLoteEscaneos(SyncUploadRequestDTO request, String staffDocumento) {
        if (request == null || request.escaneos() == null || request.escaneos().isEmpty()) {
            return new SyncUploadResponseDTO(0, 0, Collections.emptyList());
        }

        StaffEntity staff = null;
        if (staffDocumento != null && !staffDocumento.isBlank()) {
            staff = staffRepository.findByDocumentoIdentidadAndActivo(staffDocumento).orElse(null);
        }

        return ejecutarProcesamientoLote(request, staff);
    }

    private SyncUploadResponseDTO ejecutarProcesamientoLote(SyncUploadRequestDTO request, StaffEntity staff) {
        int confirmados = 0;
        int rechazados = 0;
        List<EscaneoSyncResultadoDTO> resultados = new ArrayList<>();

        for (EscaneoSyncItemDTO item : request.escaneos()) {
            try {
                EscaneoSyncResultadoDTO resultadoItem = procesarEscaneoIndividual(item, staff);
                resultados.add(resultadoItem);
                if (resultadoItem.validado()) {
                    confirmados++;
                } else {
                    rechazados++;
                }
            } catch (Exception e) {
                log.error("Error al procesar escaneo de sincronizacion para participante {}: {}", item.idParticipante(), e.getMessage());
                rechazados++;
                resultados.add(new EscaneoSyncResultadoDTO(
                        item.idParticipante(),
                        false,
                        null,
                        "Error interno al procesar escaneo: " + e.getMessage()
                ));
            }
        }

        return new SyncUploadResponseDTO(confirmados, rechazados, resultados);
    }

    private EscaneoSyncResultadoDTO procesarEscaneoIndividual(EscaneoSyncItemDTO item, StaffEntity staff) {
        BeneficioEntity beneficio = null;
        if (item.beneficioId() != null) {
            beneficio = beneficioRepository.findById(item.beneficioId()).orElse(null);
        }
        if (beneficio == null) {
            List<BeneficioEntity> activos = beneficioRepository.findByEstadoTrueOrderByOrdenAsc();
            if (!activos.isEmpty()) {
                beneficio = activos.get(0);
            }
        }

        if (beneficio == null) {
            return new EscaneoSyncResultadoDTO(
                    item.idParticipante(),
                    false,
                    null,
                    "No se encontro un beneficio valido para asociar al escaneo"
            );
        }

        ParticipantsEntity participante = null;

        // Búsqueda por UUID
        try {
            UUID partUuid = UUID.fromString(item.idParticipante().trim());
            participante = participantRepository.findById(partUuid).orElse(null);
        } catch (IllegalArgumentException ignored) {
        }

        // Fallback: búsqueda por nroDocumento o código viaje
        if (participante == null) {
            participante = participantRepository.findByNroDocumento(item.idParticipante().trim()).orElse(null);
        }
        if (participante == null) {
            participante = participantRepository.findByCodigoViaje(item.idParticipante().trim()).orElse(null);
        }

        if (participante == null) {
            return new EscaneoSyncResultadoDTO(
                    item.idParticipante(),
                    false,
                    null,
                    "Participante no encontrado en el padron del evento"
            );
        }

        long itemTimestampMs = item.timestampEscaneo() != null ? item.timestampEscaneo() : System.currentTimeMillis();
        LocalDateTime fechaItem = LocalDateTime.ofInstant(Instant.ofEpochMilli(itemTimestampMs), ZoneId.systemDefault());

        Optional<EscaneoEntity> escaneoPrevio = escaneoRepository.findByParticipanteIdAndBeneficioId(
                participante.getId(), beneficio.getId()
        );

        if (escaneoPrevio.isPresent() && Boolean.TRUE.equals(escaneoPrevio.get().getEstado())) {
            EscaneoEntity prev = escaneoPrevio.get();
            long prevTimestampMs = prev.getFechaEscaneo().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

            // Regla de Resolución de Conflictos: Menor timestamp gana (el primer escaneo físico)
            if (itemTimestampMs < prevTimestampMs) {
                prev.setFechaEscaneo(fechaItem);
                if (staff != null) {
                    prev.setStaff(staff);
                }
                escaneoRepository.save(prev);
                return new EscaneoSyncResultadoDTO(
                        item.idParticipante(),
                        true,
                        itemTimestampMs,
                        "Resolucion de conflicto: Escaneo anterior confirmado con timestamp mas antiguo"
                );
            } else {
                return new EscaneoSyncResultadoDTO(
                        item.idParticipante(),
                        false,
                        prevTimestampMs,
                        "Conflicto rechazado: El beneficio ya fue escaneado previamente a las " + prev.getFechaEscaneo()
                );
            }
        }

        try {
            EscaneoEntity nuevo = new EscaneoEntity();
            nuevo.setParticipante(participante);
            nuevo.setBeneficio(beneficio);
            nuevo.setStaff(staff);
            nuevo.setFechaEscaneo(fechaItem);
            nuevo.setEstado(true);

            escaneoRepository.save(nuevo);

            return new EscaneoSyncResultadoDTO(
                    item.idParticipante(),
                    true,
                    itemTimestampMs,
                    "Escaneo sincronizado exitosamente"
            );
        } catch (DataIntegrityViolationException e) {
            // Manejo de condición de carrera concurrente en el constraint UNIQUE
            Optional<EscaneoEntity> reintento = escaneoRepository.findByParticipanteIdAndBeneficioId(
                    participante.getId(), beneficio.getId()
            );
            if (reintento.isPresent()) {
                EscaneoEntity prev = reintento.get();
                long prevTimestampMs = prev.getFechaEscaneo().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                if (itemTimestampMs < prevTimestampMs) {
                    prev.setFechaEscaneo(fechaItem);
                    if (staff != null) {
                        prev.setStaff(staff);
                    }
                    escaneoRepository.save(prev);
                    return new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            true,
                            itemTimestampMs,
                            "Resolucion de conflicto: Escaneo anterior confirmado con timestamp mas antiguo"
                    );
                } else {
                    return new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            false,
                            prevTimestampMs,
                            "Conflicto rechazado: El beneficio ya fue escaneado previamente a las " + prev.getFechaEscaneo()
                    );
                }
            }
            throw e;
        }
    }

    /**
     * Descarga el estado de acreditación consolidado del servidor para un evento.
     */
    public SyncDownloadResponseDTO descargarEstadoConsolidado(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new IllegalArgumentException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            List<SyncParticipanteProjection> filas = escaneoRepository.findSyncParticipantes();
            List<ParticipanteSyncDTO> dtos = new ArrayList<>(filas.size());
            int totalEscaneados = 0;

            for (SyncParticipanteProjection fila : filas) {
                boolean entregado = (fila.getEscaneoId() != null);
                if (entregado) {
                    totalEscaneados++;
                }

                Long ts = fila.getFechaEscaneo() != null
                        ? fila.getFechaEscaneo().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        : null;

                dtos.add(new ParticipanteSyncDTO(
                        fila.getParticipanteId().toString(),
                        fila.getNombreCompleto() != null ? fila.getNombreCompleto() : "",
                        entregado,
                        ts,
                        fila.getDocumento(),
                        fila.getCorreo()
                ));
            }

            return new SyncDownloadResponseDTO(
                    dtos,
                    totalEscaneados,
                    System.currentTimeMillis()
            );
        });
    }
}
