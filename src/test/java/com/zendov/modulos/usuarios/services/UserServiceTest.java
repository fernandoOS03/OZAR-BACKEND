package com.zendov.modulos.usuarios.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.usuarios.dtos.UserListResponse;
import com.zendov.modulos.usuarios.dtos.UserRegisterRequest;
import com.zendov.modulos.usuarios.dtos.UserRegistrationResponse;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.enums.EstadoUsuario;
import com.zendov.modulos.usuarios.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private SecurityHelper securityHelper;
    @Mock
    private UserSessionService userSessionService;

    @InjectMocks
    private UserService userService;

    @AfterEach
    void cleanupSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void obtenerUsuarioPorId_retornaUsuarioConIdNoNulo() {
        UUID id1 = UUID.randomUUID();

        UsersEntity u1 = UsersEntity.builder()
                .userId(id1)
                .nombre("Admin")
                .apellidos("General")
                .email("admin@test.com")
                .estado(1)
                .build();

        CustomUserDetails userDetails = mock(CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(id1);
        when(securityHelper.getCurrentUser()).thenReturn(userDetails);
        when(userRepository.findById(id1)).thenReturn(Optional.of(u1));

        UserListResponse resultado = userService.obtenerUsuarioPorId(id1);

        assertNotNull(resultado);
        assertEquals(id1, resultado.userId());
        assertEquals("Admin", resultado.nombre());
        assertEquals("General", resultado.apellidos());
        assertEquals("Admin General", resultado.name());
    }

    @Test
    @DisplayName("S-03: cambiarEstado incrementa tokenVersion e invalida sesión inmediatamente si no hay sincronización TX")
    void cambiarEstado_incrementaTokenVersionEInvalidaSesion() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .estado(EstadoUsuario.ACTIVO.getCodigo())
                .tokenVersion(1)
                .build();

        CustomUserDetails userDetails = mock(CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(userId);
        when(securityHelper.getCurrentUser()).thenReturn(userDetails);
        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));

        userService.cambiarEstado(userId, EstadoUsuario.INACTIVO);

        assertEquals(EstadoUsuario.INACTIVO.getCodigo(), usuario.getEstado());
        assertEquals(2, usuario.getTokenVersion());
        verify(userRepository).save(usuario);
        verify(userSessionService).invalidate(userId);
    }

    @Test
    @DisplayName("S-03: cambiarEstado difiere la invalidación de caché a AFTER_COMMIT cuando hay sincronización TX activa")
    void cambiarEstado_conSincronizacionActiva_invalidaAfterCommit() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .estado(EstadoUsuario.ACTIVO.getCodigo())
                .tokenVersion(3)
                .build();

        CustomUserDetails userDetails = mock(CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(userId);
        when(securityHelper.getCurrentUser()).thenReturn(userDetails);
        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));

        TransactionSynchronizationManager.initSynchronization();
        userService.cambiarEstado(userId, EstadoUsuario.BLOQUEADO);

        assertEquals(EstadoUsuario.BLOQUEADO.getCodigo(), usuario.getEstado());
        assertEquals(4, usuario.getTokenVersion());
        verify(userSessionService, never()).invalidate(any());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(userSessionService, times(1)).invalidate(userId);
    }

    @Test
    @DisplayName("S-03: cambiarEstado rechaza operación cuando el usuario autenticado no es el dueño")
    void cambiarEstado_otroUsuario_lanzaAccessDenied() {
        UUID targetUserId = UUID.randomUUID();
        CustomUserDetails otherUser = mock(CustomUserDetails.class);
        when(otherUser.getUserId()).thenReturn(UUID.randomUUID());
        when(securityHelper.getCurrentUser()).thenReturn(otherUser);

        assertThrows(AccessDeniedException.class,
                () -> userService.cambiarEstado(targetUserId, EstadoUsuario.INACTIVO));

        verify(userRepository, never()).save(any());
        verify(userSessionService, never()).invalidate(any());
    }

    @Test
    @DisplayName("S-06: registrarUsuarioPublico no está anotado con @Transactional ni a nivel de clase ni de método")
    void registrarUsuarioPublico_noDebeSerTransactional() throws NoSuchMethodException {
        assertFalse(UserService.class.isAnnotationPresent(Transactional.class),
                "UserService no debe tener @Transactional a nivel de clase");
        Method method = UserService.class.getMethod("registrarUsuarioPublico", UserRegisterRequest.class);
        assertFalse(method.isAnnotationPresent(Transactional.class),
                "registrarUsuarioPublico no debe ser @Transactional");
    }

    @Test
    @DisplayName("S-06: registrarUsuarioPublico devuelve respuesta idéntica para correo nuevo y existente ejecutando BCrypt siempre")
    void registrarUsuarioPublico_nuevoYExistente_respuestaIdenticaYConstantTime() {
        UserRegisterRequest newReq = new UserRegisterRequest(
                "Ana", "Perez", null, null, "  ANA@Test.com ", "StrongPass123!");
        UserRegisterRequest existingReq = new UserRegisterRequest(
                "Ana", "Perez", null, null, "ana@test.com", "StrongPass123!");

        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded-hash");
        when(userRepository.findByEmail("ana@test.com"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(UsersEntity.builder().userId(UUID.randomUUID()).email("ana@test.com").build()));

        UserRegistrationResponse respNew = userService.registrarUsuarioPublico(newReq);
        UserRegistrationResponse respExisting = userService.registrarUsuarioPublico(existingReq);

        assertEquals(UserService.REGISTRATION_ACCEPTED_MESSAGE, respNew.message());
        assertEquals(respNew, respExisting);
        verify(passwordEncoder, times(2)).encode("StrongPass123!");
        verify(userRepository, times(1)).saveAndFlush(any(UsersEntity.class));
    }

    @Test
    @DisplayName("S-06: registrarUsuarioPublico usa PROPAGATION_REQUIRES_NEW y absorbe DataIntegrityViolationException concurrente")
    void registrarUsuarioPublico_colisionConcurrente_usaRequiresNewYNoFalla() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus txStatus = new SimpleTransactionStatus();
        ArgumentCaptor<TransactionDefinition> defCaptor = ArgumentCaptor.forClass(TransactionDefinition.class);
        when(txManager.getTransaction(defCaptor.capture())).thenReturn(txStatus);

        UserService serviceWithTx = new UserService(
                userRepository, passwordEncoder, securityHelper, userSessionService, txManager);

        UserRegisterRequest req = new UserRegisterRequest(
                "Carlos", "Lopez", null, null, "carlos@test.com", "StrongPass123!");

        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded-hash");
        when(userRepository.findByEmail("carlos@test.com")).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(UsersEntity.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        UserRegistrationResponse response = serviceWithTx.registrarUsuarioPublico(req);

        assertEquals(UserService.REGISTRATION_ACCEPTED_MESSAGE, response.message());
        assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, defCaptor.getValue().getPropagationBehavior());
        verify(txManager).rollback(txStatus);
        verify(txManager, never()).commit(any());
    }
}
