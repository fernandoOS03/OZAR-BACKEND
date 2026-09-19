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

        // ==========================================================
        // Creación de Staff
        // ==========================================================

        /**
         * @param request DTO con documento, nombre y eventoId
         * @return DTO con los datos del staff creado y el PIN en texto plano
         */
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
                // pinPlano ya NO se almacena en la entidad (eliminado en V17 por seguridad)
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

        /**
         * Listar todos los miembros del staff pertenecientes a un evento.
         */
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
                                                "******", // PIN no se expone — eliminado de la entidad por seguridad
                                                          // (V17)
                                                staff.getEstadoActivo(),
                                                staff.getEvento().getId(),
                                                staff.getEvento().getNombre()))
                                .toList();
        }

        // ==========================================================
        // Autenticación de Staff (para app móvil)
        // ==========================================================

        /**
         * Autentica a un miembro del staff con su documento de identidad y PIN.
         * Retorna un JWT que contiene el eventoId, staffId y el tenantId del evento,
         * lo que permite a la app móvil operar sobre el schema correcto.
         *
         * NOTA: El repositorio realiza un JOIN FETCH explícito sobre la relación
         * con EventoEntity para garantizar que los datos del evento estén disponibles
         * sin depender del contexto transaccional de Hibernate.
         *
         * @param request DTO con documentoIdentidad y pinAcceso
         * @return DTO con token JWT y datos del staff y evento
         */
        public StaffLoginResponseDTO login(StaffLoginRequestDTO request) {

                // 1. Buscar staff por documento (el repositorio hace JOIN FETCH con evento)
                StaffEntity staff = staffRepository
                                .findByDocumentoIdentidadAndActivo(request.documentoIdentidad())
                                .orElseThrow(() -> new BadRequestException("Credenciales inválidas"));

                // 2. Verificar PIN
                if (!passwordEncoder.matches(request.pinAcceso(), staff.getPinAcceso())) {
                        throw new BadRequestException("Credenciales inválidas");
                }

                // 3. Acceder al evento (ya cargado por el JOIN FETCH, no será null)
                EventoEntity evento = staff.getEvento();

                // 4. Construir el JWT con claims específicos del scanner
                Map<String, Object> claims = new HashMap<>();
                claims.put("staffId", staff.getId().toString());
                claims.put("eventoId", evento.getId().toString());
                claims.put("tenantId", evento.getTenantId());
                claims.put("rol", "SCANNER");

                // Usamos el documento como subject del token
                String token = jwtUtil.generarToken(staff.getDocumentoIdentidad(), claims);

                // 5. Construir respuesta con DTOs anidados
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

        // ==========================================================
        // Utilidades privadas
        // ==========================================================

        /**
         * Genera un PIN numérico de exactamente 6 dígitos usando SecureRandom.
         * El rango [100000, 999999] garantiza que el PIN siempre tenga 6 dígitos.
         */
        private String generarPin() {
                SecureRandom random = new SecureRandom();
                int pin = 100000 + random.nextInt(900000);
                return String.valueOf(pin);
        }
}
