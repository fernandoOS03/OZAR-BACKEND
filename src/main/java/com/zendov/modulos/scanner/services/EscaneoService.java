package com.zendov.modulos.scanner.services;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.modulos.scanner.repositories.StaffRepository;

@Service
public class EscaneoService {

    private final BeneficioRepository beneficioRepository;
    private final EscaneoRepository escaneoRepository;
    private final ParticipantRepository participantRepository;
    private final StaffRepository staffRepository;
    private final TenantRunner tenantRunner;
    private final SecurityHelper securityHelper;

    @Autowired
    public EscaneoService(BeneficioRepository beneficioRepository,
            EscaneoRepository escaneoRepository,
            ParticipantRepository participantRepository,
            StaffRepository staffRepository,
            TenantRunner tenantRunner,
            SecurityHelper securityHelper) {
        this.beneficioRepository = beneficioRepository;
        this.escaneoRepository = escaneoRepository;
        this.participantRepository = participantRepository;
        this.staffRepository = staffRepository;
        this.tenantRunner = tenantRunner;
        this.securityHelper = securityHelper;
    }

    public EscaneoService(BeneficioRepository beneficioRepository,
            EscaneoRepository escaneoRepository,
            ParticipantRepository participantRepository,
            StaffRepository staffRepository,
            TenantRunner tenantRunner) {
        this(beneficioRepository, escaneoRepository, participantRepository, staffRepository, tenantRunner, null);
    }

    @Transactional
    public RegistrarEscaneoResponseDTO registrarEscaneo(RegistrarEscaneoRequestDTO request) {
        StaffEntity staff = resolverStaffAutenticado();
        return ejecutarRegistroEscaneo(request, staff);
    }

    @Transactional
    public RegistrarEscaneoResponseDTO registrarEscaneo(RegistrarEscaneoRequestDTO request, UUID staffId) {
        StaffEntity staff = staffId != null ? staffRepository.findById(staffId).orElse(null) : null;
        return ejecutarRegistroEscaneo(request, staff);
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

    private RegistrarEscaneoResponseDTO ejecutarRegistroEscaneo(RegistrarEscaneoRequestDTO request, StaffEntity staff) {
        BeneficioEntity beneficio = beneficioRepository.findById(request.beneficioId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Beneficio no encontrado con ID: " + request.beneficioId()));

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
                participante.getId(), beneficio.getId());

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
                    "ATENCIÓN: Este beneficio YA FUE ENTREGADO previamente el " + prev.getFechaEscaneo() + " por "
                            + staffPrevNombre,
                    prev.getFechaEscaneo(),
                    staffPrevNombre);
        }

        if (escaneoPrevio.isPresent()) {
            EscaneoEntity reactivado = escaneoPrevio.get();
            reactivado.setEstado(true);
            reactivado.setFechaEscaneo(LocalDateTime.now());
            reactivado.setStaff(staff);
            EscaneoEntity guardado = escaneoRepository.save(reactivado);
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
                    staff != null ? staff.getNombreCompleto() : null);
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
                staff != null ? staff.getNombreCompleto() : null);
    }
}
