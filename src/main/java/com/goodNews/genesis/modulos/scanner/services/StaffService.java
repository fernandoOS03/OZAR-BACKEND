package com.goodNews.genesis.modulos.scanner.services;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.security.jwt.JwtUtil;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.StaffResponseDTO;
import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import com.goodNews.genesis.modulos.scanner.repositories.StaffRepository;
import java.util.List;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class StaffService {

        private final StaffRepository staffRepository;
        private final EventoRepository eventoRepository;
        private final PasswordEncoder passwordEncoder;
        private final JwtUtil jwtUtil;

        @Transactional
        public CrearStaffResponseDTO crearStaff(UUID eventoId, CrearStaffRequestDTO request) {

                EventoEntity evento = eventoRepository.findById(eventoId)
                                .orElseThrow(() -> new ResourceNotFoundException(
                                                "Evento no encontrado con ID: " + eventoId));

                if (staffRepository.existsByDocumentoIdentidadAndEventoId(
                                request.documentoIdentidad(), eventoId)) {
                        throw new BadRequestException(
                                        "Ya existe un staff con ese documento en el evento '" + evento.getNombre()
                                                        + "'");
                }

                String pinEnTextoPlano = generarPin();

                StaffEntity staff = new StaffEntity();
                staff.setDocumentoIdentidad(request.documentoIdentidad());
                staff.setNombreCompleto(request.nombreCompleto());
                staff.setEvento(evento);
                staff.setPinAcceso(passwordEncoder.encode(pinEnTextoPlano));
                staff.setEstadoActivo(true);

                StaffEntity staffGuardado = staffRepository.save(staff);

                return new CrearStaffResponseDTO(
                                staffGuardado.getId(),
                                staffGuardado.getNombreCompleto(),
                                staffGuardado.getDocumentoIdentidad(),
                                pinEnTextoPlano,
                                evento.getId(),
                                evento.getNombre());
        }

        @Transactional(readOnly = true)
        public List<StaffResponseDTO> listarStaffPorEvento(UUID eventoId) {
                if (!eventoRepository.existsById(eventoId)) {
                        throw new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId);
                }
                return staffRepository.findByEventoId(eventoId)
                                .stream()
                                .map(staff -> new StaffResponseDTO(
                                                staff.getId(),
                                                staff.getNombreCompleto(),
                                                staff.getDocumentoIdentidad(),
                                                "******",
                                                staff.getEstadoActivo(),
                                                staff.getEvento().getId(),
                                                staff.getEvento().getNombre()))
                                .toList();
        }

        public StaffLoginResponseDTO login(StaffLoginRequestDTO request) {

                StaffEntity staff = staffRepository
                                .findByDocumentoIdentidadAndActivo(request.documentoIdentidad())
                                .orElseThrow(() -> new BadRequestException("Credenciales inválidas"));

                if (!passwordEncoder.matches(request.pinAcceso(), staff.getPinAcceso())) {
                        throw new BadRequestException("Credenciales inválidas");
                }

                EventoEntity evento = staff.getEvento();

                Map<String, Object> claims = new HashMap<>();
                claims.put("staffId", staff.getId().toString());
                claims.put("eventoId", evento.getId().toString());
                claims.put("tenantId", evento.getTenantId());
                claims.put("rol", "SCANNER");

                String token = jwtUtil.generarToken(staff.getDocumentoIdentidad(), claims);

                StaffLoginResponseDTO.EventoInfoDTO eventoDTO = new StaffLoginResponseDTO.EventoInfoDTO(
                                evento.getId(),
                                evento.getNombre(),
                                evento.getSlug(),
                                evento.getTenantId());

                StaffLoginResponseDTO.StaffInfoDTO staffDTO = new StaffLoginResponseDTO.StaffInfoDTO(
                                staff.getId(),
                                staff.getNombreCompleto(),
                                staff.getDocumentoIdentidad(),
                                eventoDTO);

                return new StaffLoginResponseDTO(token, staffDTO);
        }

        private String generarPin() {
                SecureRandom random = new SecureRandom();
                int pin = 100000 + random.nextInt(900000);
                return String.valueOf(pin);
        }
}
