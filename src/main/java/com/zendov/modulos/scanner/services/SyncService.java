package com.zendov.modulos.scanner.services;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.*;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.modulos.scanner.repositories.StaffRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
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
    private final SecurityHelper securityHelper;

    @Autowired
    public SyncService(
            BeneficioRepository beneficioRepository,
            EscaneoRepository escaneoRepository,
            ParticipantRepository participantRepository,
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            TenantRunner tenantRunner,
            SecurityHelper securityHelper) {
        this.beneficioRepository = beneficioRepository;
        this.escaneoRepository = escaneoRepository;
        this.participantRepository = participantRepository;
        this.staffRepository = staffRepository;
        this.eventoRepository = eventoRepository;
        this.tenantRunner = tenantRunner;
        this.securityHelper = securityHelper;
    }

    public SyncService(
            BeneficioRepository beneficioRepository,
            EscaneoRepository escaneoRepository,
            ParticipantRepository participantRepository,
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            TenantRunner tenantRunner) {
        this(beneficioRepository, escaneoRepository, participantRepository, staffRepository, eventoRepository, tenantRunner, null);
    }

    /**
     * Procesa un lote de escaneos recibidos desde un dispositivo móvil offline.
     * Ejecuta dentro del TenantContext con resolución de conflictos idempotente
     * (menor timestamp gana). Realiza prefetch en lote y persistencia con saveAll().
     */
    @Transactional
    public SyncUploadResponseDTO procesarLoteEscaneos(SyncUploadRequestDTO request) {
        if (request == null || request.escaneos() == null || request.escaneos().isEmpty()) {
            return new SyncUploadResponseDTO(0, 0, Collections.emptyList());
        }

        StaffEntity staff = resolverStaffAutenticado();
        return ejecutarProcesamientoLote(request, staff);
    }

    @Transactional
    public SyncUploadResponseDTO procesarLoteEscaneos(SyncUploadRequestDTO request, UUID staffId) {
        if (request == null || request.escaneos() == null || request.escaneos().isEmpty()) {
            return new SyncUploadResponseDTO(0, 0, Collections.emptyList());
        }

        StaffEntity staff = staffId != null ? staffRepository.findById(staffId).orElse(null) : null;
        return ejecutarProcesamientoLote(request, staff);
    }

    private StaffEntity resolverStaffAutenticado() {
        if (securityHelper == null) {
            return null;
        }
        CustomUserDetails cud = null;
        try {
            cud = securityHelper.getCurrentUser();
        } catch (AuthenticationCredentialsNotFoundException ignored) {
            cud = securityHelper.getCurrentUserOrNull();
        }
        if (cud != null && cud.isStaff() && cud.getUserId() != null) {
            return staffRepository.findById(cud.getUserId()).orElse(null);
        }
        return null;
    }

    private SyncUploadResponseDTO ejecutarProcesamientoLote(SyncUploadRequestDTO request, StaffEntity staff) {
        int confirmados = 0;
        int rechazados = 0;
        List<EscaneoSyncResultadoDTO> resultados = new ArrayList<>();

        // 1. Prefetch en lote de beneficios activos / solicitados
        Set<UUID> beneficioIds = new HashSet<>();
        for (EscaneoSyncItemDTO item : request.escaneos()) {
            if (item.beneficioId() != null) {
                beneficioIds.add(item.beneficioId());
            }
        }
        Map<UUID, BeneficioEntity> beneficiosMap = new HashMap<>();
        if (!beneficioIds.isEmpty()) {
            List<BeneficioEntity> listaBeneficios = beneficioRepository.findAllById(beneficioIds);
            for (BeneficioEntity b : listaBeneficios) {
                beneficiosMap.put(b.getId(), b);
            }
            // Fallback para mocks que solo stubbean findById
            for (UUID bId : beneficioIds) {
                if (!beneficiosMap.containsKey(bId)) {
                    beneficioRepository.findById(bId).ifPresent(b -> beneficiosMap.put(b.getId(), b));
                }
            }
        }

        // 2. Prefetch en lote de participantes (UUIDs, DNIs, Códigos de Viaje)
        Set<UUID> partUuids = new HashSet<>();
        Set<String> partDnis = new HashSet<>();
        Set<String> partCodigos = new HashSet<>();

        for (EscaneoSyncItemDTO item : request.escaneos()) {
            if (item.idParticipante() != null && !item.idParticipante().isBlank()) {
                String idLimpio = item.idParticipante().trim();
                try {
                    partUuids.add(UUID.fromString(idLimpio));
                } catch (IllegalArgumentException ignored) {
                    partDnis.add(idLimpio);
                    partCodigos.add(idLimpio);
                }
            }
            if (item.documentoIdentidad() != null && !item.documentoIdentidad().isBlank()) {
                partDnis.add(item.documentoIdentidad().trim());
            }
            if (item.codigoViaje() != null && !item.codigoViaje().isBlank()) {
                partCodigos.add(item.codigoViaje().trim());
            }
        }

        Map<UUID, ParticipantsEntity> participantesPorId = new HashMap<>();
        Map<String, ParticipantsEntity> participantesPorDni = new HashMap<>();
        Map<String, ParticipantsEntity> participantesPorCodigo = new HashMap<>();

        if (!partUuids.isEmpty()) {
            List<ParticipantsEntity> porId = participantRepository.findAllById(partUuids);
            for (ParticipantsEntity p : porId) {
                participantesPorId.put(p.getId(), p);
                registrarEnMapas(p, participantesPorDni, participantesPorCodigo);
            }
            // Fallback para mocks
            for (UUID pid : partUuids) {
                if (!participantesPorId.containsKey(pid)) {
                    participantRepository.findById(pid).ifPresent(p -> {
                        participantesPorId.put(p.getId(), p);
                        registrarEnMapas(p, participantesPorDni, participantesPorCodigo);
                    });
                }
            }
        }
        if (!partDnis.isEmpty()) {
            List<ParticipantsEntity> porDni = participantRepository.findByNroDocumentoIn(partDnis);
            for (ParticipantsEntity p : porDni) {
                participantesPorId.put(p.getId(), p);
                registrarEnMapas(p, participantesPorDni, participantesPorCodigo);
            }
        }
        if (!partCodigos.isEmpty()) {
            List<ParticipantsEntity> porCodigo = participantRepository.findByCodigoViajeIn(partCodigos);
            for (ParticipantsEntity p : porCodigo) {
                participantesPorId.put(p.getId(), p);
                registrarEnMapas(p, participantesPorDni, participantesPorCodigo);
            }
        }

        // 3. Prefetch evento para validación de reloj
        Long minAllowedMs = null;
        String currentTenant = TenantContext.getCurrentTenant();
        if (currentTenant != null && !currentTenant.isBlank()
                && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
            EventoEntity evento = eventoRepository.findByTenantId(currentTenant).orElse(null);
            if (evento != null && evento.getFechaInicio() != null) {
                minAllowedMs = evento.getFechaInicio().minusDays(7)
                        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            }
        }

        // 4. Prefetch en lote de escaneos existentes para los participantes resueltos
        Set<UUID> resolvedPartIds = new HashSet<>(participantesPorId.keySet());
        Map<String, EscaneoEntity> escaneosExistentesMap = new HashMap<>();

        if (!resolvedPartIds.isEmpty()) {
            List<EscaneoEntity> escaneos = escaneoRepository.findByParticipanteIdIn(resolvedPartIds);
            for (EscaneoEntity e : escaneos) {
                if (e.getParticipante() != null && e.getBeneficio() != null) {
                    escaneosExistentesMap.put(e.getParticipante().getId() + "_" + e.getBeneficio().getId(), e);
                }
            }
        }

        // 5. Procesamiento en memoria (sin queries individuales)
        long nowMs = System.currentTimeMillis();
        List<EscaneoEntity> escaneosAGuardar = new ArrayList<>();

        for (EscaneoSyncItemDTO item : request.escaneos()) {
            try {
                if (item.beneficioId() == null) {
                    rechazados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            false,
                            null,
                            "El ID del beneficio es obligatorio"));
                    continue;
                }

                BeneficioEntity beneficio = beneficiosMap.get(item.beneficioId());
                if (beneficio == null) {
                    rechazados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            false,
                            null,
                            "No se encontro un beneficio valido para asociar al escaneo"));
                    continue;
                }

                ParticipantsEntity participante = resolverParticipanteEnMemoria(item, participantesPorId, participantesPorDni, participantesPorCodigo);
                if (participante == null) {
                    rechazados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            false,
                            null,
                            "Participante no encontrado en el padron del evento"));
                    continue;
                }

                long itemTimestampMs = item.timestampEscaneo() != null ? item.timestampEscaneo() : nowMs;
                boolean enElFuturo = itemTimestampMs > (nowMs + 5_000L);
                boolean anteriorAlLimite = minAllowedMs != null && itemTimestampMs < minAllowedMs;
                if (enElFuturo || anteriorAlLimite) {
                    itemTimestampMs = nowMs;
                }

                LocalDateTime fechaItem = LocalDateTime.ofInstant(Instant.ofEpochMilli(itemTimestampMs), ZoneId.systemDefault());

                String key = participante.getId() + "_" + beneficio.getId();
                EscaneoEntity escaneoPrevio = escaneosExistentesMap.get(key);

                if (escaneoPrevio != null && Boolean.TRUE.equals(escaneoPrevio.getEstado())) {
                    long prevTimestampMs = escaneoPrevio.getFechaEscaneo().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    if (itemTimestampMs < prevTimestampMs) {
                        escaneoPrevio.setFechaEscaneo(fechaItem);
                        if (escaneoPrevio.getStaff() == null && staff != null) {
                            escaneoPrevio.setStaff(staff);
                        }
                        escaneosAGuardar.add(escaneoPrevio);
                        confirmados++;
                        resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                true,
                                itemTimestampMs,
                                "Resolucion de conflicto: Escaneo anterior confirmado con timestamp mas antiguo"));
                    } else {
                        rechazados++;
                        resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                false,
                                prevTimestampMs,
                                "Conflicto rechazado: El beneficio ya fue escaneado previamente a las "
                                        + escaneoPrevio.getFechaEscaneo()));
                    }
                } else {
                    EscaneoEntity nuevo = new EscaneoEntity();
                    nuevo.setParticipante(participante);
                    nuevo.setBeneficio(beneficio);
                    nuevo.setStaff(staff);
                    nuevo.setFechaEscaneo(fechaItem);
                    nuevo.setEstado(true);

                    escaneosAGuardar.add(nuevo);
                    escaneosExistentesMap.put(key, nuevo);
                    confirmados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                true,
                                itemTimestampMs,
                                "Escaneo sincronizado exitosamente"));
                }
            } catch (Exception e) {
                log.error("Error al procesar escaneo de sincronizacion para participante {}: {}", item.idParticipante(),
                        e.getMessage());
                rechazados++;
                resultados.add(new EscaneoSyncResultadoDTO(
                        item.idParticipante(),
                        false,
                        null,
                        "Error interno al procesar escaneo: " + e.getMessage()));
            }
        }

        // 6. Persistencia en lote
        if (!escaneosAGuardar.isEmpty()) {
            escaneoRepository.saveAll(escaneosAGuardar);
        }

        return new SyncUploadResponseDTO(confirmados, rechazados, resultados);
    }

    private void registrarEnMapas(ParticipantsEntity p, Map<String, ParticipantsEntity> porDni, Map<String, ParticipantsEntity> porCodigo) {
        String dni = p.getIdentificador() != null ? p.getIdentificador() : p.getNroDocumento();
        if (dni != null) {
            porDni.put(dni.trim(), p);
        }
        if (p.getCodigoViaje() != null) {
            porCodigo.put(p.getCodigoViaje().trim(), p);
        }
    }

    private ParticipantsEntity resolverParticipanteEnMemoria(
            EscaneoSyncItemDTO item,
            Map<UUID, ParticipantsEntity> porId,
            Map<String, ParticipantsEntity> porDni,
            Map<String, ParticipantsEntity> porCodigo) {
        ParticipantsEntity p = null;
        if (item.idParticipante() != null && !item.idParticipante().isBlank()) {
            String idLimpio = item.idParticipante().trim();
            try {
                UUID partUuid = UUID.fromString(idLimpio);
                p = porId.get(partUuid);
            } catch (IllegalArgumentException ignored) {
            }
            if (p == null) {
                p = porDni.get(idLimpio);
            }
            if (p == null) {
                p = porCodigo.get(idLimpio);
            }
        }
        if (p == null && item.documentoIdentidad() != null && !item.documentoIdentidad().isBlank()) {
            p = porDni.get(item.documentoIdentidad().trim());
        }
        if (p == null && item.codigoViaje() != null && !item.codigoViaje().isBlank()) {
            p = porCodigo.get(item.codigoViaje().trim());
        }
        return p;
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
                        fila.getCorreo()));
            }

            return new SyncDownloadResponseDTO(
                    dtos,
                    totalEscaneados,
                    System.currentTimeMillis());
        });
    }
}
