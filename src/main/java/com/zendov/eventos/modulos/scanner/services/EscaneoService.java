package com.zendov.eventos.modulos.scanner.services;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.eventos.core.exceptions.BadRequestException;
import com.zendov.eventos.core.exceptions.ResourceNotFoundException;
import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.core.multitenancy.TenantRunner;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.eventos.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.zendov.eventos.modulos.scanner.entities.BeneficioEntity;
import com.zendov.eventos.modulos.scanner.entities.EscaneoEntity;
import com.zendov.eventos.modulos.scanner.entities.StaffEntity;
import com.zendov.eventos.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.eventos.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.eventos.modulos.scanner.repositories.StaffRepository;


@Service
public class EscaneoService {

    private final BeneficioRepository beneficioRepository;
    private final EscaneoRepository escaneoRepository;
    private final ParticipantRepository participantRepository;
    private final StaffRepository staffRepository;
    private final TenantRunner tenantRunner;

    public EscaneoService(BeneficioRepository beneficioRepository,
                          EscaneoRepository escaneoRepository,
                          ParticipantRepository participantRepository,
                          StaffRepository staffRepository,
                          TenantRunner tenantRunner) {
        this.beneficioRepository = beneficioRepository;
        this.escaneoRepository = escaneoRepository;
        this.participantRepository = participantRepository;
        this.staffRepository = staffRepository;
        this.tenantRunner = tenantRunner;
    }

    @Transactional
    public RegistrarEscaneoResponseDTO registrarEscaneo(RegistrarEscaneoRequestDTO request, String staffDocumento) {
        StaffEntity staff = null;
        if (staffDocumento != null && !staffDocumento.isBlank()) {
            staff = staffRepository.findByDocumentoIdentidadAndActivo(staffDocumento).orElse(null);
        }
        return ejecutarRegistroEscaneo(request, staff);
    }

    private RegistrarEscaneoResponseDTO ejecutarRegistroEscaneo(RegistrarEscaneoRequestDTO request, StaffEntity staff) {
        BeneficioEntity beneficio = beneficioRepository.findById(request.beneficioId())
                .orElseThrow(() -> new ResourceNotFoundException("Beneficio no encontrado con ID: " + request.beneficioId()));

        if (!Boolean.TRUE.equals(beneficio.getEstado())) {
            throw new BadRequestException("El beneficio '" + beneficio.getNombre() + "' se encuentra deshabilitado");
        }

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
                false,
                "Beneficio entregado exitosamente a " + participante.getNombres() + " " + participante.getApellidos(),
                guardado.getFechaEscaneo(),
                staff != null ? staff.getNombreCompleto() : null
        );
    }
}
