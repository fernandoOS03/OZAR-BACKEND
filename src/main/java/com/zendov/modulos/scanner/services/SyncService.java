package com.zendov.modulos.scanner.services;

import com.zendov.core.exceptions.EventFinishedException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.eventos.utils.FormConfigFechaHelper;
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
        this.beneficioRepository = Objects.requireNonNull(beneficioRepository, "beneficioRepository no puede ser null");
        this.escaneoRepository = Objects.requireNonNull(escaneoRepository, "escaneoRepository no puede ser null");
        this.participantRepository = Objects.requireNonNull(participantRepository, "participantRepository no puede ser null");
        this.staffRepository = Objects.requireNonNull(staffRepository, "staffRepository no puede ser null");
        this.eventoRepository = Objects.requireNonNull(eventoRepository, "eventoRepository no puede ser null");
        this.tenantRunner = Objects.requireNonNull(tenantRunner, "tenantRunner no puede ser null");
        this.securityHelper = Objects.requireNonNull(securityHelper, "securityHelper no puede ser null");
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
                if (Boolean.TRUE.equals(b.getEstado())) {
                    beneficiosMap.put(b.getId(), b);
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
            if (evento != null) {
                minAllowedMs = FormConfigFechaHelper.extraerFechaInicio(evento.getFormConfig())
                        .map(fechaInicio -> fechaInicio.minusDays(7)
                                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
                        .orElse(null);
            }
        }

        // 4. Prefetch en lote de escaneos existentes para los participantes resueltos
        Set<UUID> resolvedPartIds = new HashSet<>(participantesPorId.keySet());
        Map<String, EscaneoEntity> escaneosExistentesMap = new HashMap<>();

        if (!resolvedPartIds.isEmpty()) {
            // Adquirir locks en orden determinista en una sola llamada SQL para evitar deadlocks y roundtrips N+1
            List<String> clavesLock = request.escaneos().stream()
                    .filter(item -> item.beneficioId() != null)
                    .map(item -> {
                        ParticipantsEntity p = resolverParticipanteEnMemoria(
                                item, participantesPorId, participantesPorDni, participantesPorCodigo);
                        return p != null ? p.getId() + ":" + item.beneficioId() : null;
                    })
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .sorted()
                    .toList();
            if (!clavesLock.isEmpty()) {
                escaneoRepository.adquirirLocksEscaneo(String.join(",", clavesLock));
            }

            List<EscaneoEntity> escaneos = escaneoRepository.findAllByParticipanteIdIn(resolvedPartIds);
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
                            null,
                            false,
                            EscaneoSyncEstado.RECHAZADO,
                            null,
                            null,
                            "El ID del beneficio es obligatorio"));
                    continue;
                }

                BeneficioEntity beneficio = beneficiosMap.get(item.beneficioId());
                if (beneficio == null) {
                    rechazados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            item.beneficioId(),
                            false,
                            EscaneoSyncEstado.RECHAZADO,
                            null,
                            null,
                            "No se encontro un beneficio valido para asociar al escaneo"));
                    continue;
                }

                ParticipantsEntity participante = resolverParticipanteEnMemoria(item, participantesPorId, participantesPorDni, participantesPorCodigo);
                if (participante == null) {
                    rechazados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                            item.idParticipante(),
                            item.beneficioId(),
                            false,
                            EscaneoSyncEstado.RECHAZADO,
                            null,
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
                    String staffOriginalNombre = escaneoPrevio.getStaff() != null
                            ? escaneoPrevio.getStaff().getNombreCompleto()
                            : null;
                    boolean mismoStaff = staff != null
                            && escaneoPrevio.getStaff() != null
                            && Objects.equals(staff.getId(), escaneoPrevio.getStaff().getId());

                    if (itemTimestampMs < prevTimestampMs) {
                        escaneoPrevio.setFechaEscaneo(fechaItem);
                        escaneoPrevio.setUpdatedAt(LocalDateTime.now());
                        if (escaneoPrevio.getStaff() == null && staff != null) {
                            escaneoPrevio.setStaff(staff);
                        }
                        if (escaneoPrevio.getDeviceId() == null) {
                            escaneoPrevio.setDeviceId(item.deviceId() != null ? item.deviceId() : request.deviceId());
                        }
                        escaneosAGuardar.add(escaneoPrevio);
                        confirmados++;
                        resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                item.beneficioId(),
                                true,
                                EscaneoSyncEstado.CONFIRMADO,
                                itemTimestampMs,
                                escaneoPrevio.getStaff() != null ? escaneoPrevio.getStaff().getNombreCompleto() : null,
                                "Resolucion de conflicto: Escaneo anterior confirmado con timestamp mas antiguo"));
                    } else if (itemTimestampMs == prevTimestampMs && (mismoStaff || escaneoPrevio.getStaff() == null)) {
                        confirmados++;
                        resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                item.beneficioId(),
                                true,
                                EscaneoSyncEstado.CONFIRMADO,
                                prevTimestampMs,
                                staffOriginalNombre,
                                "Escaneo ya confirmado previamente (idempotente)"));
                    } else {
                        rechazados++;
                        resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                item.beneficioId(),
                                false,
                                EscaneoSyncEstado.YA_ENTREGADO,
                                prevTimestampMs,
                                staffOriginalNombre,
                                "Conflicto rechazado: El beneficio ya fue escaneado previamente a las "
                                        + escaneoPrevio.getFechaEscaneo()));
                    }
                } else if (escaneoPrevio != null) {
                    escaneoPrevio.setStaff(staff);
                    escaneoPrevio.setFechaEscaneo(fechaItem);
                    escaneoPrevio.setEstado(true);
                    escaneoPrevio.setDeviceId(item.deviceId() != null ? item.deviceId() : request.deviceId());
                    escaneoPrevio.setUpdatedAt(LocalDateTime.now());
                    escaneosAGuardar.add(escaneoPrevio);
                    confirmados++;
                    resultados.add(new EscaneoSyncResultadoDTO(item.idParticipante(), item.beneficioId(), true, EscaneoSyncEstado.CONFIRMADO, itemTimestampMs, staff != null ? staff.getNombreCompleto() : null, "Escaneo sincronizado exitosamente"));
                } else {
                    EscaneoEntity nuevo = new EscaneoEntity();
                    nuevo.setParticipante(participante);
                    nuevo.setBeneficio(beneficio);
                    nuevo.setStaff(staff);
                    nuevo.setFechaEscaneo(fechaItem);
                    nuevo.setEstado(true);
                    nuevo.setDeviceId(item.deviceId() != null ? item.deviceId() : request.deviceId());
                    nuevo.setUpdatedAt(LocalDateTime.now());

                    escaneosAGuardar.add(nuevo);
                    escaneosExistentesMap.put(key, nuevo);
                    confirmados++;
                    resultados.add(new EscaneoSyncResultadoDTO(
                                item.idParticipante(),
                                item.beneficioId(),
                                true,
                                EscaneoSyncEstado.CONFIRMADO,
                                itemTimestampMs,
                                staff != null ? staff.getNombreCompleto() : null,
                                "Escaneo sincronizado exitosamente"));
                }
            } catch (Exception e) {
                String ref = java.util.UUID.randomUUID().toString().substring(0, 8);
                log.error("[ref={}] Error al procesar escaneo de sincronizacion para participante {}", ref,
                        item.idParticipante(), e);
                rechazados++;
                resultados.add(new EscaneoSyncResultadoDTO(
                        item.idParticipante(),
                        item.beneficioId(),
                        false,
                        EscaneoSyncEstado.RECHAZADO,
                        null,
                        null,
                        "Error interno al procesar escaneo (ref " + ref + ")"));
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

    private static final int DEFAULT_DOWNLOAD_PAGE_SIZE = 500;
    private static final int MAX_DOWNLOAD_PAGE_SIZE = 1000;
    private static final long DELTA_OVERLAP_MS = 30_000L;

    /**
     * Descarga el estado de acreditación consolidado del servidor para un evento (completo).
     */
    public SyncDownloadResponseDTO descargarEstadoConsolidado(UUID eventoId) {
        return descargarEstadoConsolidado(eventoId, null, null, null);
    }

    /**
     * Descarga el estado consolidado o incremental (delta) paginado del servidor para un evento.
     * Incluye el estado de cada beneficio por participante en bloque (sin N+1) y los beneficios activos.
     * El cursor [timestampServidor] se captura al inicio de la consulta y el filtro delta aplica
     * un margen de solapamiento de 30 s para evitar perder transacciones concurrentes.
     */
    public SyncDownloadResponseDTO descargarEstadoConsolidado(
            UUID eventoId,
            Long sinceMs,
            Integer page,
            Integer size) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));
        if (evento.isFinalizado() && securityHelper != null) {
            CustomUserDetails cud = securityHelper.getCurrentUserOrNull();
            if (cud != null && cud.isStaff()) {
                throw new EventFinishedException("El evento ya ha finalizado. Tus credenciales han sido deshabilitadas.");
            }
        }

        long serverStartMs = System.currentTimeMillis();
        boolean isDelta = sinceMs != null && sinceMs > 0L;
        int effectivePage = page != null && page >= 0 ? page : 0;
        int effectiveSize = size != null && size > 0
                ? Math.min(size, MAX_DOWNLOAD_PAGE_SIZE)
                : DEFAULT_DOWNLOAD_PAGE_SIZE;
        int offset = effectivePage * effectiveSize;
        int limitPlusOne = effectiveSize + 1;

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            List<SyncParticipanteProjection> filasRaw;
            if (isDelta) {
                long adjustedSinceMs = Math.max(0L, sinceMs - DELTA_OVERLAP_MS);
                LocalDateTime sinceDateTime = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(adjustedSinceMs), ZoneId.systemDefault());
                filasRaw = escaneoRepository.findSyncParticipantesDeltaPaginado(sinceDateTime, limitPlusOne, offset);
            } else {
                filasRaw = escaneoRepository.findSyncParticipantesPaginado(limitPlusOne, offset);
            }

            boolean hasMore = filasRaw.size() > effectiveSize;
            List<SyncParticipanteProjection> filas = hasMore
                    ? filasRaw.subList(0, effectiveSize)
                    : filasRaw;

            List<BeneficioEntity> beneficiosActivos = effectivePage == 0
                    ? beneficioRepository.findAllByOrderByOrdenAsc()
                    : Collections.emptyList();

            List<BeneficioResponseDTO> beneficiosDto = beneficiosActivos.stream()
                    .map(b -> new BeneficioResponseDTO(
                            b.getId(),
                            b.getNombre(),
                            b.getOrden(),
                            b.getEstado(),
                            evento.getId(),
                            evento.getNombre()))
                    .toList();

            List<UUID> participanteIds = filas.stream()
                    .map(SyncParticipanteProjection::getParticipanteId)
                    .filter(Objects::nonNull)
                    .toList();

            Map<UUID, List<EscaneoEntity>> escaneosPorParticipante = new HashMap<>();
            if (!participanteIds.isEmpty()) {
                List<EscaneoEntity> escaneos = escaneoRepository.findAllByParticipanteIdIn(participanteIds);
                for (EscaneoEntity e : escaneos) {
                    UUID pid = e.getParticipanteId();
                    if (pid != null) {
                        escaneosPorParticipante.computeIfAbsent(pid, k -> new ArrayList<>()).add(e);
                    }
                }
            }

            List<ParticipanteSyncDTO> dtos = new ArrayList<>(filas.size());
            int totalEscaneados = 0;

            for (SyncParticipanteProjection fila : filas) {
                boolean eliminado = Boolean.TRUE.equals(fila.getEliminado());
                List<EscaneoEntity> escaneosPart = escaneosPorParticipante.getOrDefault(
                        fila.getParticipanteId(), Collections.emptyList());

                List<BeneficioEstadoSyncDTO> beneficiosEstado = new ArrayList<>(escaneosPart.size());
                Long maxTs = null;
                boolean tieneEntregado = false;

                for (EscaneoEntity e : escaneosPart) {
                    if (e.getBeneficio() == null) continue;
                    boolean entregado = Boolean.TRUE.equals(e.getEstado());
                    Long tsEsc = e.getFechaEscaneo() != null
                            ? e.getFechaEscaneo().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            : null;
                    if (entregado) {
                        tieneEntregado = true;
                        if (tsEsc != null && (maxTs == null || tsEsc > maxTs)) {
                            maxTs = tsEsc;
                        }
                    }
                    beneficiosEstado.add(new BeneficioEstadoSyncDTO(
                            e.getBeneficio().getId(),
                            e.getBeneficio().getNombre(),
                            e.getBeneficio().getOrden(),
                            entregado,
                            tsEsc,
                            e.getStaff() != null ? e.getStaff().getId().toString() : null,
                            e.getStaff() != null ? e.getStaff().getNombreCompleto() : null,
                            e.getDeviceId()));
                }

                if (tieneEntregado && !eliminado) {
                    totalEscaneados++;
                }

                dtos.add(new ParticipanteSyncDTO(
                        fila.getParticipanteId().toString(),
                        fila.getNombreCompleto() != null ? fila.getNombreCompleto() : "",
                        tieneEntregado,
                        maxTs,
                        fila.getDocumento(),
                        fila.getCorreo(),
                        beneficiosEstado,
                        eliminado));
            }

            return new SyncDownloadResponseDTO(
                    dtos,
                    totalEscaneados,
                    serverStartMs,
                    evento.getId(),
                    beneficiosDto,
                    isDelta,
                    effectivePage,
                    effectiveSize,
                    hasMore);
        });
    }
}
