package com.goodNews.genesis.modulos.scanner.services;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantRunner;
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
    private final TenantRunner tenantRunner;

    public RegistrarEscaneoResponseDTO registrarEscaneo(RegistrarEscaneoRequestDTO request, String staffDocumento) {
        BeneficioEntity beneficio = beneficioRepository.findById(request.beneficioId())
                .orElseThrow(() -> new ResourceNotFoundException("Beneficio no encontrado con ID: " + request.beneficioId()));

        if (!Boolean.TRUE.equals(beneficio.getEstado())) {
            throw new BadRequestException("El beneficio '" + beneficio.getNombre() + "' se encuentra deshabilitado");
        }

        EventoEntity evento = beneficio.getEvento();

        StaffEntity staff = null;
        if (staffDocumento != null && !staffDocumento.isBlank()) {
            staff = staffRepository.findByDocumentoIdentidadAndActivo(staffDocumento).orElse(null);
        }

        final StaffEntity finalStaff = staff;

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            ParticipantsEntity participante = null;
            if (request.participanteId() != null) {
                participante = participantRepository.findById(request.participanteId()).orElse(null);
            }
            if (participante == null && request.documentoIdentidad() != null && !request.documentoIdentidad().isBlank()) {
                participante = participantRepository.findByNroDocumento(request.documentoIdentidad()).orElse(null);
            }
            if (participante == null && request.codigoViaje() != null && !request.codigoViaje().isBlank()) {
                participante = participantRepository.findByCodigoViaje(request.codigoViaje()).orElse(null);
            }

            if (participante == null) {
                throw new ResourceNotFoundException("Participante no encontrado con los criterios proporcionados");
            }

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
                        true,
                        "ATENCIÓN: Este beneficio YA FUE ENTREGADO previamente el " + prev.getFechaEscaneo() + " por " + staffPrevNombre,
                        prev.getFechaEscaneo(),
                        staffPrevNombre
                );
            }

            EscaneoEntity nuevoEscaneo = new EscaneoEntity();
            nuevoEscaneo.setParticipanteId(participante.getId());
            nuevoEscaneo.setEventoId(evento.getId());
            nuevoEscaneo.setBeneficio(beneficio);
            nuevoEscaneo.setStaff(finalStaff);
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
                    false,
                    "Beneficio entregado exitosamente a " + participante.getNombres() + " " + participante.getApellidos(),
                    guardado.getFechaEscaneo(),
                    finalStaff != null ? finalStaff.getNombreCompleto() : null
            );
        });
    }
}
