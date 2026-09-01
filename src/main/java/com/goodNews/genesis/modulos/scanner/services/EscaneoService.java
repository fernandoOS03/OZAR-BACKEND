package com.goodNews.genesis.modulos.scanner.services;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.entities.EscaneoEntity;
import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;
import com.goodNews.genesis.modulos.scanner.repositories.EscaneoRepository;
import com.goodNews.genesis.modulos.scanner.repositories.StaffRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EscaneoService {

    private final BeneficioRepository beneficioRepository;
    private final EscaneoRepository escaneoRepository;
    private final ParticipantRepository participantRepository;
    private final StaffRepository staffRepository;

    /**
     * Registra un escaneo / entrega de beneficio a un participante desde la App Móvil.
     * Verifica si el beneficio ya fue entregado previamente para evitar duplicados.
     *
     * @param request DTO con beneficioId e identificador de participante (participanteId, documentoIdentidad o codigoViaje)
     * @param staffDocumento Documento del staff autenticado (opcional)
     * @return DTO de respuesta indicando resultado del escaneo
     */
    @Transactional
    public RegistrarEscaneoResponseDTO registrarEscaneo(RegistrarEscaneoRequestDTO request, String staffDocumento) {
        // 1. Obtener beneficio
        BeneficioEntity beneficio = beneficioRepository.findById(request.beneficioId())
                .orElseThrow(() -> new ResourceNotFoundException("Beneficio no encontrado con ID: " + request.beneficioId()));

        if (!Boolean.TRUE.equals(beneficio.getEstado())) {
            throw new BadRequestException("El beneficio '" + beneficio.getNombre() + "' se encuentra deshabilitado");
        }

        EventoEntity evento = beneficio.getEvento();

        // 2. Obtener staff opcional si viene documento
        StaffEntity staff = null;
        if (staffDocumento != null && !staffDocumento.isBlank()) {
            staff = staffRepository.findByDocumentoIdentidadAndActivo(staffDocumento).orElse(null);
        }

        // 3. Conmutar al tenant del evento para buscar al participante
        String tenantAnterior = TenantContext.getCurrentTenant();
        try {
            TenantContext.setCurrentTenant(evento.getTenantId());

            ParticipantsEntity participante = null;
            if (request.participanteId() != null) {
                participante = participantRepository.findById(request.participanteId()).orElse(null);
            }
            if (participante == null && request.documentoIdentidad() != null && !request.documentoIdentidad().isBlank()) {
                participante = participantRepository.findByNroDocumentoAny(request.documentoIdentidad()).orElse(null);
            }
            if (participante == null && request.codigoViaje() != null && !request.codigoViaje().isBlank()) {
                participante = participantRepository.findByCodigoViaje(request.codigoViaje()).orElse(null);
            }

            if (participante == null) {
                throw new ResourceNotFoundException("Participante no encontrado con los criterios proporcionados");
            }

            // 4. Verificar si ya existía un escaneo previo
            Optional<EscaneoEntity> escaneoPrevio = escaneoRepository.findByParticipanteIdAndBeneficioId(
                    participante.getId(), beneficio.getId()
            );

            if (escaneoPrevio.isPresent() && Boolean.TRUE.equals(escaneoPrevio.get().getEstado())) {
                EscaneoEntity prev = escaneoPrevio.get();
                String staffPrevNombre = prev.getStaff() != null ? prev.getStaff().getNombreCompleto() : "Staff";
                return new RegistrarEscaneoResponseDTO(
                        prev.getId(),
                        participante.getId(),
                        participante.getNombres() + " " + participante.getApellidos(),
                        participante.getIdentificador(),
                        beneficio.getId(),
                        beneficio.getNombre(),
                        true, // Ya fue entregado previamente
                        "ATENCIÓN: Este beneficio YA FUE ENTREGADO previamente el " + prev.getFechaEscaneo() + " por " + staffPrevNombre,
                        prev.getFechaEscaneo(),
                        staffPrevNombre
                );
            }

            // 5. Crear y guardar nuevo escaneo
            EscaneoEntity nuevoEscaneo = new EscaneoEntity();
            nuevoEscaneo.setParticipante(participante);
            nuevoEscaneo.setBeneficio(beneficio);
            nuevoEscaneo.setStaff(staff);
            nuevoEscaneo.setFechaEscaneo(LocalDateTime.now());
            nuevoEscaneo.setEstado(true);

            EscaneoEntity guardado = escaneoRepository.save(nuevoEscaneo);

            return new RegistrarEscaneoResponseDTO(
                    guardado.getId(),
                    participante.getId(),
                    participante.getNombres() + " " + participante.getApellidos(),
                    participante.getIdentificador(),
                    beneficio.getId(),
                    beneficio.getNombre(),
                    false, // Nueva entrega exitosa
                    "Beneficio entregado exitosamente a " + participante.getNombres() + " " + participante.getApellidos(),
                    guardado.getFechaEscaneo(),
                    staff != null ? staff.getNombreCompleto() : null
            );

        } finally {
            if (tenantAnterior != null) {
                TenantContext.setCurrentTenant(tenantAnterior);
            } else {
                TenantContext.clear();
            }
        }
    }
}
