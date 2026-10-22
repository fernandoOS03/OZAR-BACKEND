package com.zendov.modulos.scanner.services;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtUtil;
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

    private final StaffRepository staffRepository;
    private final EventoRepository eventoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TenantRunner tenantRunner;
    private final RateLimitingService rateLimitingService;

    @Autowired
    public StaffService(StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            @Autowired(required = false) TenantRunner tenantRunner,
            @Autowired(required = false) RateLimitingService rateLimitingService) {
        this.staffRepository = staffRepository;
        this.eventoRepository = eventoRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.tenantRunner = tenantRunner;
        this.rateLimitingService = rateLimitingService;
    }

    public StaffService(StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            TenantRunner tenantRunner) {
        this(staffRepository, eventoRepository, passwordEncoder, jwtUtil, tenantRunner, null);
    }

    public StaffService(StaffRepository staffRepository,
            EventoRepository eventoRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil) {
        this(staffRepository, eventoRepository, passwordEncoder, jwtUtil, null, null);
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

    @Transactional(readOnly = true)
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

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request) {
        return login(request, "0.0.0.0");
    }

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request, String tenantHeader, String clientIp) {
        return login(request, clientIp);
    }

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request, String clientIp) {
        String rateLimitKey = "scanner:" + (clientIp != null ? clientIp : "0.0.0.0") + ":" + request.documentoIdentidad().trim();
        if (rateLimitingService != null) {
            rateLimitingService.checkAllowed(rateLimitKey);
        }

        // Buscar al staff activo asociado al documento de identidad
        List<StaffEntity> candidatos = staffRepository.findActivosByDocumentoIdentidad(request.documentoIdentidad().trim());

        // Si candidatos está vacío, intentar fallback para asegurar compatibilidad
        if (candidatos.isEmpty()) {
            staffRepository.findByDocumentoIdentidadAndActivo(request.documentoIdentidad().trim())
                    .ifPresent(candidatos::add);
        }

        if (identifier == null) {
            throw new BadRequestException("Se requiere el identificador o slug del evento para iniciar sesión");
        }

        final String lookupId = identifier;
        final EventoEntity evento = eventoRepository.findByTenantIdAndActivoTrue(lookupId)
                .or(() -> eventoRepository.findBySlugAndActivoTrue(lookupId))
                .orElseThrow(() -> {
                    return new BadRequestException("Evento no encontrado o inactivo");
                });

        final EventoEntity finalEvento = evento;
        return tenantRunner.runInTenant(finalEvento.getTenantId(), () -> {
            StaffEntity staff = staffRepository
                    .findByDocumentoIdentidadAndActivo(request.documentoIdentidad())
                    .orElse(null);

            if (staff == null || !passwordEncoder.matches(request.pinAcceso(), staff.getPinAcceso())) {
                throw new BadRequestException("Credenciales inválidas");
            }

            if (rateLimitingService != null) {
                rateLimitingService.recordFailure(rateLimitKey);
            }
            throw new BadRequestException("El evento asignado se encuentra inactivo o no existe");
        }

        if (rateLimitingService != null) {
            rateLimitingService.reset(rateLimitKey);
        }

        Supplier<StaffLoginResponseDTO> tokenSupplier = () -> {
            Map<String, Object> claims = new HashMap<>();
            claims.put("token_type", "STAFF");
            claims.put("rol", "STAFF_SCANNER");
            claims.put("sub", staff.getId().toString());
            claims.put("evento_id", finalEvento.getId().toString());
            claims.put("tenant_id", finalEvento.getTenantId());
            claims.put("staffId", staff.getId().toString());
            claims.put("tenantId", finalEvento.getTenantId());

            String token = jwtUtil.generarToken(staff.getId().toString(), claims);

            StaffLoginResponseDTO.EventoInfoDTO eventoDTO = new StaffLoginResponseDTO.EventoInfoDTO(
                    finalEvento.getId(),
                    finalEvento.getNombre(),
                    finalEvento.getSlug(),
                    finalEvento.getTenantId());

            StaffLoginResponseDTO.StaffInfoDTO staffDTO = new StaffLoginResponseDTO.StaffInfoDTO(
                    staff.getId(),
                    staff.getNombreCompleto(),
                    staff.getDocumentoIdentidad(),
                    eventoDTO);

            return new StaffLoginResponseDTO(token, staffDTO);
        };

        if (tenantRunner != null && finalEvento.getTenantId() != null) {
            return tenantRunner.runInTenant(finalEvento.getTenantId(), tokenSupplier);
        }
        return tokenSupplier.get();
    }

    private String generarPin() {
        SecureRandom random = new SecureRandom();
        int pin = 100000 + random.nextInt(900000);
        return String.valueOf(pin);
    }
}
