package com.zendov.modulos.scanner.services;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.EventFinishedException;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.modulos.scanner.dtos.StaffResponseDTO;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.StaffRepository;

@Service
public class StaffService {

    public static final String DUMMY_HASH = "$2a$10$7EqJtq98hPqEX7fNZaFWoOHi9m3k6fQ2k0n0b1k9k8y6bJ0Y0vC1S";

    private final StaffRepository staffRepository;
    private final EventoRepository eventoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TenantRunner tenantRunner;
    private final RateLimitingService rateLimitingService;
    private final EventModuleCapabilityService eventModuleCapabilityService;
    private final UserSessionService userSessionService;

    @Autowired
    public StaffService(
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            TenantRunner tenantRunner,
            RateLimitingService rateLimitingService,
            @Autowired(required = false) EventModuleCapabilityService eventModuleCapabilityService,
            @Autowired(required = false) UserSessionService userSessionService) {
        this.staffRepository = Objects.requireNonNull(staffRepository, "staffRepository no puede ser null");
        this.eventoRepository = Objects.requireNonNull(eventoRepository, "eventoRepository no puede ser null");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder no puede ser null");
        this.jwtUtil = Objects.requireNonNull(jwtUtil, "jwtUtil no puede ser null");
        this.tenantRunner = Objects.requireNonNull(tenantRunner, "tenantRunner no puede ser null");
        this.rateLimitingService = Objects.requireNonNull(rateLimitingService, "rateLimitingService no puede ser null");
        this.eventModuleCapabilityService = eventModuleCapabilityService;
        this.userSessionService = userSessionService;
    }

    public StaffService(
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            TenantRunner tenantRunner,
            RateLimitingService rateLimitingService,
            EventModuleCapabilityService eventModuleCapabilityService) {
        this(staffRepository, eventoRepository, passwordEncoder, jwtUtil, tenantRunner, rateLimitingService,
                eventModuleCapabilityService, null);
    }

    public StaffService(
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            TenantRunner tenantRunner,
            RateLimitingService rateLimitingService) {
        this(staffRepository, eventoRepository, passwordEncoder, jwtUtil, tenantRunner, rateLimitingService, null, null);
    }

    public StaffService(
            StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            TenantRunner tenantRunner) {
        this(staffRepository, eventoRepository, passwordEncoder, jwtUtil, tenantRunner, new RateLimitingService(), null, null);
    }

    public CrearStaffResponseDTO crearStaff(UUID eventoId, CrearStaffRequestDTO request) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        final EventoEntity finalEvento = evento;
        Supplier<CrearStaffResponseDTO> action = () -> {
            if (staffRepository.existsByDocumentoIdentidadAndEventoId(request.documentoIdentidad().trim(), finalEvento.getId())) {
                throw new BadRequestException(
                        "Ya existe un staff con ese documento en el evento '" + finalEvento.getNombre() + "'");
            }

            String pinEnTextoPlano = generarPin();

            StaffEntity staff = new StaffEntity();
            staff.setDocumentoIdentidad(request.documentoIdentidad().trim());
            staff.setNombreCompleto(request.nombreCompleto().trim());
            staff.setPinAcceso(passwordEncoder.encode(pinEnTextoPlano));
            staff.setEstadoActivo(true);
            staff.setTokenVersion(1);
            staff.setEvento(finalEvento);

            StaffEntity staffGuardado = staffRepository.save(staff);

            return new CrearStaffResponseDTO(
                    staffGuardado.getId(),
                    staffGuardado.getNombreCompleto(),
                    staffGuardado.getDocumentoIdentidad(),
                    pinEnTextoPlano,
                    finalEvento.getId(),
                    finalEvento.getNombre());
        };

        if (tenantRunner != null && finalEvento.getTenantId() != null) {
            return tenantRunner.runInTenant(finalEvento.getTenantId(), action);
        }
        return action.get();
    }

    public List<StaffResponseDTO> listarStaffPorEvento(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        final EventoEntity finalEvento = evento;
        Supplier<List<StaffResponseDTO>> action = () -> staffRepository.findByEventoId(eventoId)
                .stream()
                .map(staff -> new StaffResponseDTO(
                        staff.getId(),
                        staff.getNombreCompleto(),
                        staff.getDocumentoIdentidad(),
                        staff.getEstadoActivo(),
                        finalEvento.getId(),
                        finalEvento.getNombre()))
                .toList();

        if (tenantRunner != null && finalEvento.getTenantId() != null) {
            return tenantRunner.runInTenant(finalEvento.getTenantId(), action);
        }
        return action.get();
    }

    public CrearStaffResponseDTO regenerarPin(UUID eventoId, UUID staffId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenant(evento.getTenantId(), () -> {
            StaffEntity staff = staffRepository.findById(staffId)
                    .orElseThrow(() -> new ResourceNotFoundException("Staff no encontrado con ID: " + staffId));
            validarStaffDelEvento(staff, eventoId);

            String pin = generarPin();
            staff.setPinAcceso(passwordEncoder.encode(pin));
            staff.setEstadoActivo(true);
            int nextVersion = (staff.getTokenVersion() != null ? staff.getTokenVersion() : 1) + 1;
            staff.setTokenVersion(nextVersion);
            StaffEntity guardado = staffRepository.save(staff);
            if (userSessionService != null && guardado.getId() != null) {
                userSessionService.invalidateStaff(guardado.getId());
            }

            return new CrearStaffResponseDTO(
                    guardado.getId(),
                    guardado.getNombreCompleto(),
                    guardado.getDocumentoIdentidad(),
                    pin,
                    evento.getId(),
                    evento.getNombre());
        });
    }

    public StaffResponseDTO cambiarEstado(UUID eventoId, UUID staffId, boolean activo) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenant(evento.getTenantId(), () -> {
            StaffEntity staff = staffRepository.findById(staffId)
                    .orElseThrow(() -> new ResourceNotFoundException("Staff no encontrado con ID: " + staffId));
            validarStaffDelEvento(staff, eventoId);
            staff.setEstadoActivo(activo);
            int nextVersion = (staff.getTokenVersion() != null ? staff.getTokenVersion() : 1) + 1;
            staff.setTokenVersion(nextVersion);
            StaffEntity actualizado = staffRepository.save(staff);
            if (userSessionService != null && actualizado.getId() != null) {
                userSessionService.invalidateStaff(actualizado.getId());
            }
            return new StaffResponseDTO(
                    actualizado.getId(),
                    actualizado.getNombreCompleto(),
                    actualizado.getDocumentoIdentidad(),
                    actualizado.getEstadoActivo(),
                    evento.getId(),
                    evento.getNombre());
        });
    }

    private void validarStaffDelEvento(StaffEntity staff, UUID eventoId) {
        if (staff.getEvento() == null || !eventoId.equals(staff.getEvento().getId())) {
            throw new ResourceNotFoundException("Staff no encontrado en el evento indicado");
        }
    }

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request) {
        return login(request, "0.0.0.0");
    }

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request, String clientIp) {
        String ip = (clientIp != null && !clientIp.isBlank()) ? clientIp.trim() : "0.0.0.0";
        String doc = (request.documentoIdentidad() != null) ? request.documentoIdentidad().trim() : "";
        String docHash = hashDocumento(doc);

        // M-10: Tres cubos de rate limit independientes:
        // 1. Por IP (80 req/min): tolera Wi-Fi NAT compartido en recintos de eventos
        // 2. Por documento hasheado (5 req/min): protege contra rotación de IPs / proxies
        // 3. Global (300 req/min): protege contra ataques volumétricos distribuidos
        rateLimitingService.checkAllowed("scanner:ip:" + ip, 80);
        rateLimitingService.checkAllowed("scanner:doc:" + docHash, 5);
        rateLimitingService.checkAllowed("scanner:global", 300);

        // Buscar al staff activo asociado al documento de identidad
        List<StaffEntity> candidatos = staffRepository.findActivosByDocumentoIdentidad(doc);

        // Si candidatos está vacío, intentar fallback para asegurar compatibilidad
        if (candidatos.isEmpty()) {
            staffRepository.findByDocumentoIdentidadAndActivo(doc)
                    .ifPresent(candidatos::add);
        }

        String rawPin = (request.pinAcceso() != null) ? request.pinAcceso().trim() : "";
        StaffEntity staff = null;
        if (!candidatos.isEmpty()) {
            for (StaffEntity s : candidatos) {
                String pinHash = (s.getPinAcceso() != null && !s.getPinAcceso().isBlank())
                        ? s.getPinAcceso()
                        : DUMMY_HASH;
                if (passwordEncoder.matches(rawPin, pinHash)) {
                    staff = s;
                    break;
                }
            }
        } else {
            // Protección contra timing attacks: ejecutar siempre BCrypt (B-02)
            passwordEncoder.matches(rawPin, DUMMY_HASH);
        }

        if (staff == null) {
            throw new BadCredentialsException("Credenciales inválidas");
        }

        final EventoEntity finalEvento = staff.getEvento();
        if (finalEvento == null || !finalEvento.isActivo()) {
            throw new BadRequestException("El evento asignado se encuentra inactivo o no existe");
        }
        if (finalEvento.isFinalizado()) {
            throw new EventFinishedException("El evento ya ha finalizado. Tus credenciales han sido deshabilitadas.");
        }
        if (eventModuleCapabilityService != null
                && !eventModuleCapabilityService.isModuleEnabledForEntity(finalEvento, ModuloEnum.CHECKIN)) {
            throw new ModuleDisabledException(ModuloEnum.CHECKIN);
        }

        final StaffEntity finalStaff = staff;

        // Resetear solo el cubo de documento ante login exitoso para el usuario legítimo
        rateLimitingService.reset("scanner:doc:" + docHash);

        Supplier<StaffLoginResponseDTO> tokenSupplier = () -> {
            Map<String, Object> claims = new HashMap<>();
            claims.put("token_type", "STAFF");
            claims.put("rol", "STAFF_SCANNER");
            claims.put("sub", finalStaff.getId().toString());
            claims.put("evento_id", finalEvento.getId().toString());
            claims.put("tenant_id", finalEvento.getTenantId());
            claims.put("staffId", finalStaff.getId().toString());
            claims.put("tenantId", finalEvento.getTenantId());
            claims.put("sv", finalStaff.getTokenVersion() != null ? finalStaff.getTokenVersion() : 1);

            String token = jwtUtil.generarToken(finalStaff.getId().toString(), claims);

            StaffLoginResponseDTO.EventoInfoDTO eventoDTO = new StaffLoginResponseDTO.EventoInfoDTO(
                    finalEvento.getId(),
                    finalEvento.getNombre(),
                    finalEvento.getSlug(),
                    finalEvento.getTenantId());

            StaffLoginResponseDTO.StaffInfoDTO staffDTO = new StaffLoginResponseDTO.StaffInfoDTO(
                    finalStaff.getId(),
                    finalStaff.getNombreCompleto(),
                    finalStaff.getDocumentoIdentidad(),
                    eventoDTO);

            return new StaffLoginResponseDTO(token, staffDTO);
        };

        if (tenantRunner != null && finalEvento.getTenantId() != null) {
            return tenantRunner.runInTenant(finalEvento.getTenantId(), tokenSupplier);
        }
        return tokenSupplier.get();
    }

    private String hashDocumento(String doc) {
        if (doc == null || doc.isBlank()) {
            return "empty";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(doc.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(doc.hashCode());
        }
    }

    private String generarPin() {
        SecureRandom random = new SecureRandom();
        int pin = 10000000 + random.nextInt(90000000);
        return String.valueOf(pin);
    }
}
