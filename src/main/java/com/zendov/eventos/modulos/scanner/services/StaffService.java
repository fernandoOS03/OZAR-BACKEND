package com.zendov.eventos.modulos.scanner.services;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.eventos.core.exceptions.BadRequestException;
import com.zendov.eventos.core.exceptions.ResourceNotFoundException;
import com.zendov.eventos.core.multitenancy.TenantRunner;
import com.zendov.eventos.core.security.jwt.JwtUtil;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffResponseDTO;
import com.zendov.eventos.modulos.scanner.entities.StaffEntity;
import com.zendov.eventos.modulos.scanner.repositories.StaffRepository;

@Service
public class StaffService {

    private final StaffRepository staffRepository;
    private final EventoRepository eventoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TenantRunner tenantRunner;

    @Autowired
    public StaffService(StaffRepository staffRepository,
                        EventoRepository eventoRepository,
                        PasswordEncoder passwordEncoder,
                        JwtUtil jwtUtil,
                        @Autowired(required = false) TenantRunner tenantRunner) {
        this.staffRepository = staffRepository;
        this.eventoRepository = eventoRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.tenantRunner = tenantRunner;
    }

    public StaffService(StaffRepository staffRepository,
                        EventoRepository eventoRepository,
                        PasswordEncoder passwordEncoder,
                        JwtUtil jwtUtil) {
        this(staffRepository, eventoRepository, passwordEncoder, jwtUtil, null);
    }

    @Transactional
    public CrearStaffResponseDTO crearStaff(UUID eventoId, CrearStaffRequestDTO request) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        final EventoEntity finalEvento = evento;
        return tenantRunner.runInTenant(finalEvento.getTenantId(), () -> {
            if (staffRepository.existsByDocumentoIdentidad(request.documentoIdentidad())) {
                throw new BadRequestException(
                        "Ya existe un staff con ese documento en el evento '" + finalEvento.getNombre() + "'");
            }

            String pinEnTextoPlano = generarPin();

            StaffEntity staff = new StaffEntity();
            staff.setDocumentoIdentidad(request.documentoIdentidad());
            staff.setNombreCompleto(request.nombreCompleto());
            staff.setPinAcceso(passwordEncoder.encode(pinEnTextoPlano));
            staff.setEstadoActivo(true);

            StaffEntity staffGuardado = staffRepository.save(staff);

            return new CrearStaffResponseDTO(
                    staffGuardado.getId(),
                    staffGuardado.getNombreCompleto(),
                    staffGuardado.getDocumentoIdentidad(),
                    pinEnTextoPlano,
                    finalEvento.getId(),
                    finalEvento.getNombre()
            );
        });
    }

    @Transactional(readOnly = true)
    public List<StaffResponseDTO> listarStaffPorEvento(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        final EventoEntity finalEvento = evento;
        return tenantRunner.runInTenant(finalEvento.getTenantId(), () ->
                staffRepository.findAllByOrderByNombreCompletoAsc()
                        .stream()
                        .map(staff -> new StaffResponseDTO(
                                staff.getId(),
                                staff.getNombreCompleto(),
                                staff.getDocumentoIdentidad(),
                                "******",
                                staff.getEstadoActivo(),
                                finalEvento.getId(),
                                finalEvento.getNombre()
                        ))
                        .toList()
        );
    }

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request) {
        return login(request, null);
    }

    public StaffLoginResponseDTO login(StaffLoginRequestDTO request, String tenantHeader) {
        String identifier = null;
        if (tenantHeader != null && !tenantHeader.isBlank()) {
            identifier = tenantHeader.trim();
        } else if (request.tenantId() != null && !request.tenantId().isBlank()) {
            identifier = request.tenantId().trim();
        } else if (request.eventoSlug() != null && !request.eventoSlug().isBlank()) {
            identifier = request.eventoSlug().trim();
        }

        if (identifier == null) {
            throw new BadRequestException("Se requiere el identificador o slug del evento para iniciar sesión");
        }

        final String lookupId = identifier;
        final EventoEntity evento = eventoRepository.findByTenantIdAndActivoTrue(lookupId)
                .or(() -> eventoRepository.findBySlugAndActivoTrue(lookupId))
                .orElseThrow(() -> new BadRequestException("Evento no encontrado o inactivo"));

        final EventoEntity finalEvento = evento;
        return tenantRunner.runInTenant(finalEvento.getTenantId(), () -> {
            StaffEntity staff = staffRepository
                    .findByDocumentoIdentidadAndActivo(request.documentoIdentidad())
                    .orElseThrow(() -> new BadRequestException("Credenciales inválidas"));

            if (!passwordEncoder.matches(request.pinAcceso(), staff.getPinAcceso())) {
                throw new BadRequestException("Credenciales inválidas");
            }

            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", staff.getId().toString());
            claims.put("rol", "STAFF_SCANNER");
            claims.put("evento_id", finalEvento.getId().toString());
            claims.put("tenant_id", finalEvento.getTenantId());
            claims.put("documento", staff.getDocumentoIdentidad());
            claims.put("staffId", staff.getId().toString());
            claims.put("tenantId", finalEvento.getTenantId());

            String token = jwtUtil.generarToken(staff.getId().toString(), claims);

            StaffLoginResponseDTO.EventoInfoDTO eventoDTO = new StaffLoginResponseDTO.EventoInfoDTO(
                    finalEvento.getId(),
                    finalEvento.getNombre(),
                    finalEvento.getSlug(),
                    finalEvento.getTenantId()
            );

            StaffLoginResponseDTO.StaffInfoDTO staffDTO = new StaffLoginResponseDTO.StaffInfoDTO(
                    staff.getId(),
                    staff.getNombreCompleto(),
                    staff.getDocumentoIdentidad(),
                    eventoDTO
            );

            return new StaffLoginResponseDTO(token, staffDTO);
        });
    }

    private String generarPin() {
        SecureRandom random = new SecureRandom();
        int pin = 100000 + random.nextInt(900000);
        return String.valueOf(pin);
    }
}
