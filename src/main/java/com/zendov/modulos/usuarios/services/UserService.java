package com.zendov.modulos.usuarios.services;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.usuarios.dtos.UserListResponse;
import com.zendov.modulos.usuarios.dtos.UserRegisterRequest;
import com.zendov.modulos.usuarios.dtos.UserRegistrationResponse;
import com.zendov.modulos.usuarios.dtos.UserUpdateRequest;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.enums.EstadoUsuario;
import com.zendov.modulos.usuarios.repositories.UserRepository;

@Slf4j
@Service
public class UserService {

    public static final String REGISTRATION_ACCEPTED_MESSAGE =
            "Si el correo es válido y no estaba registrado, tu cuenta ha sido procesada. Ya puedes iniciar sesión.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecurityHelper securityHelper;
    private final UserSessionService userSessionService;
    private final PlatformTransactionManager transactionManager;

    @Autowired
    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            SecurityHelper securityHelper,
            @Autowired(required = false) UserSessionService userSessionService,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.securityHelper = securityHelper;
        this.userSessionService = userSessionService;
        this.transactionManager = transactionManager;
    }

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            SecurityHelper securityHelper,
            UserSessionService userSessionService) {
        this(userRepository, passwordEncoder, securityHelper, userSessionService, null);
    }

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            SecurityHelper securityHelper) {
        this(userRepository, passwordEncoder, securityHelper, null, null);
    }

    public UserRegistrationResponse registrarUsuarioPublico(UserRegisterRequest dto) {
        String email = dto.email().trim().toLowerCase();
        // Siempre ejecutar BCrypt antes de consultar/insertar para mantener tiempo constante
        // y evitar enumeración de correos por latencia.
        String encodedPassword = passwordEncoder.encode(dto.password());

        if (userRepository.findByEmail(email).isEmpty()) {
            UsersEntity newUser = UsersEntity.builder()
                    .nombre(dto.nombre().trim())
                    .apellidos(dto.apellidos())
                    .fechaNacimiento(dto.fechaNacimiento())
                    .genero(dto.genero())
                    .email(email)
                    .password(encodedPassword)
                    .estado(EstadoUsuario.ACTIVO.getCodigo())
                    .rol("ORGANIZADOR")
                    .build();

            try {
                if (transactionManager != null) {
                    TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                    txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                    txTemplate.executeWithoutResult(status -> userRepository.saveAndFlush(newUser));
                } else {
                    userRepository.saveAndFlush(newUser);
                }
            } catch (DataIntegrityViolationException ex) {
                log.debug("Registro duplicado concurrente ignorado para evitar enumeración de correos");
            }
        }

        return new UserRegistrationResponse(REGISTRATION_ACCEPTED_MESSAGE);
    }

    @Transactional
    public void cambiarEstado(UUID userId, EstadoUsuario estado) {
        assertOwner(userId);
        if (estado == null) {
            throw new BadRequestException("El estado del usuario es obligatorio");
        }

        UsersEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
        user.setEstado(estado.getCodigo());
        int currentVersion = user.getTokenVersion() != null ? user.getTokenVersion() : 1;
        user.setTokenVersion(currentVersion + 1);
        userRepository.save(user);

        invalidateSessionAfterCommit(userId);
    }

    @Transactional(readOnly = true)
    public UserListResponse obtenerUsuarioPorId(UUID userId) {
        assertOwner(userId);
        UsersEntity usuario = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
        return new UserListResponse(
                usuario.getUserId(),
                usuario.getNombre(),
                usuario.getApellidos(),
                usuario.getEmail(),
                usuario.getEstado(),
                usuario.getLogoUrl());
    }

    @Transactional
    public UserListResponse actualizarUsuario(UUID userId, UserUpdateRequest dto) {
        assertOwner(userId);
        UsersEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));

        if (dto.nombre() != null && !dto.nombre().isBlank()) {
            user.setNombre(dto.nombre().trim());
        }
        if (dto.apellidos() != null) {
            user.setApellidos(dto.apellidos().trim());
        }
        if (dto.email() != null && !dto.email().isBlank()) {
            String nuevoEmail = dto.email().trim().toLowerCase();
            if (!nuevoEmail.equalsIgnoreCase(user.getEmail())) {
                userRepository.findByEmail(nuevoEmail).ifPresent(u -> {
                    if (!u.getUserId().equals(userId)) {
                        throw new BadRequestException("El correo ya está en uso por otro usuario");
                    }
                });
                user.setEmail(nuevoEmail);
            }
        }
        // logoUrl eliminado de este DTO (C-01): el logo solo cambia vía
        // POST /api/v1/usuarios/{id}/logo, que valida tipo binario, pertenencia
        // y gestiona el borrado del archivo anterior de forma segura.

        UsersEntity saved = userRepository.save(user);
        return new UserListResponse(
                saved.getUserId(),
                saved.getNombre(),
                saved.getApellidos(),
                saved.getEmail(),
                saved.getEstado(),
                saved.getLogoUrl());
    }

    private void invalidateSessionAfterCommit(UUID userId) {
        if (userSessionService == null || userId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        userSessionService.invalidate(userId);
                    } catch (Exception ex) {
                        log.warn("Error invalidando caché de sesión para usuario {} tras commit: {}", userId, ex.getMessage());
                    }
                }
            });
        } else {
            userSessionService.invalidate(userId);
        }
    }

    /**
     * Valida que el usuario autenticado sea el dueño exclusivo de la cuenta indicada (AUTH-11a).
     */
    private void assertOwner(UUID requestedUserId) {
        CustomUserDetails currentUser = securityHelper.getCurrentUser();
        if (currentUser == null || currentUser.getUserId() == null || !currentUser.getUserId().equals(requestedUserId)) {
            throw new AccessDeniedException("Acceso denegado: no tiene permisos para acceder o modificar los datos de otro usuario");
        }
    }
}
