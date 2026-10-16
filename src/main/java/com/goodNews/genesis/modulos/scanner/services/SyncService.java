package com.goodNews.genesis.modulos.scanner.services;

import com.goodNews.genesis.core.multitenancy.TenantRunner;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.scanner.dtos.*;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.entities.EscaneoEntity;
import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;
import com.goodNews.genesis.modulos.scanner.repositories.EscaneoRepository;
import com.goodNews.genesis.modulos.scanner.repositories.StaffRepository;
import lombok.extern.slf4j.Slf4j;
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
     * Implementa resolución de conflictos: menor timestamp gana (el primer escaneo físico).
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

        final StaffEntity finalStaff = staff;
        int confirmados = 0;
        int rechazados = 0;
        List<EscaneoSyncResultadoDTO> resultados = new ArrayList<>();

        for (EscaneoSyncItemDTO item : request.escaneos()) {
            try {
                EscaneoSyncResultadoDTO resultadoItem = procesarEscaneoIndividual(item, finalStaff);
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
        // Determinar beneficio objetivo
        BeneficioEntity beneficio = null;
        if (item.beneficioId() != null) {
            beneficio = beneficioRepository.findById(item.beneficioId()).orElse(null);
        }
        if (beneficio == null && staff != null && staff.getEvento() != null) {
            List<BeneficioEntity> activos = beneficioRepository.findActivosByEventoIdOrderByOrdenAsc(staff.getEvento().getId());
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

        EventoEntity evento = beneficio.getEvento();
        final BeneficioEntity finalBeneficio = beneficio;

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            ParticipantsEntity participante = null;

            // Intentar búsqueda por UUID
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
                    participante.getId(), finalBeneficio.getId()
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

            // Primer escaneo para este participante y beneficio
            EscaneoEntity nuevo = new EscaneoEntity();
            nuevo.setParticipanteId(participante.getId());
            nuevo.setEventoId(evento.getId());
            nuevo.setBeneficio(finalBeneficio);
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
        });
    }

    /**
     * Descarga el estado de acreditación consolidado del servidor para un evento.
     */
    public SyncDownloadResponseDTO descargarEstadoConsolidado(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new IllegalArgumentException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            List<ParticipantsEntity> todos = participantRepository.findAll();
            List<EscaneoEntity> escaneos = escaneoRepository.findByEventoIdWithFetch(eventoId);

            Map<UUID, EscaneoEntity> escaneosPorParticipante = new HashMap<>();
            for (EscaneoEntity e : escaneos) {
                if (Boolean.TRUE.equals(e.getEstado())) {
                    escaneosPorParticipante.put(e.getParticipanteId(), e);
                }
            }

            List<ParticipanteSyncDTO> dtos = new ArrayList<>();
            int totalEscaneados = 0;

            for (ParticipantsEntity p : todos) {
                EscaneoEntity esc = escaneosPorParticipante.get(p.getId());
                boolean entregado = (esc != null);
                if (entregado) totalEscaneados++;

                Long ts = esc != null ? esc.getFechaEscaneo().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() : null;
                String doc = p.getRespuestasDinamicas() != null ? (String) p.getRespuestasDinamicas().get("nroDocumento") : null;
                String correo = p.getRespuestasDinamicas() != null ? (String) p.getRespuestasDinamicas().get("correo") : null;

                dtos.add(new ParticipanteSyncDTO(
                        p.getId().toString(),
                        p.getNombres() + " " + p.getApellidos(),
                        entregado,
                        ts,
                        doc != null ? doc : p.getIdentificador(),
                        correo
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
