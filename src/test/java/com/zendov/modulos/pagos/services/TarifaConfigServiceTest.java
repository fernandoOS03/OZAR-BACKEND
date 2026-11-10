package com.zendov.modulos.pagos.services;

import com.zendov.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TarifaConfigServiceTest {

    @Mock
    private TarifaConfigRepository repository;

    @Mock
    private TarifaEvaluatorService tarifaEvaluatorService;

    @Mock
    private AccountPayRepository accountPayRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private TransaccionRepository transaccionRepository;

    @InjectMocks
    private TarifaConfigService tarifaConfigService;

    private UUID tarifaVipId;
    private TarifaConfigEntity tarifaVip;
    private TarifaConfigEntity tarifaBase;

    @BeforeEach
    void setUp() {
        tarifaVipId = UUID.randomUUID();
        tarifaVip = new TarifaConfigEntity();
        tarifaVip.setId(tarifaVipId);
        tarifaVip.setNombre("VIP");
        tarifaVip.setPrecios(Map.of(MonedasEnum.PEN, new BigDecimal("150.00")));
        tarifaVip.setEsTarifaBase(false);

        tarifaBase = new TarifaConfigEntity();
        tarifaBase.setId(UUID.randomUUID());
        tarifaBase.setNombre("GENERAL_BASE");
        tarifaBase.setPrecios(Map.of(MonedasEnum.PEN, new BigDecimal("50.00")));
        tarifaBase.setEsTarifaBase(true);
    }

    @Test
    @DisplayName("Al eliminar una tarifa, desbloquea las cuentas sin abonos y preserva las que tienen abonos usando saveAll")
    void alEliminarTarifa_desbloqueaCuentasSinAbonosYPreservaConAbonos() {
        when(repository.findById(tarifaVipId)).thenReturn(Optional.of(tarifaVip));
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifaBase));
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.of(tarifaBase));

        // Participante 1: Sin abonos (debe desbloquearse)
        UUID p1Id = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);
        p1.setCategoriaTarifa("VIP");

        AccountPayEntity cuenta1 = new AccountPayEntity();
        cuenta1.setId(UUID.randomUUID());
        cuenta1.setParticipante(p1);
        cuenta1.setTarifaCongelada(new BigDecimal("150.00"));
        cuenta1.setTarifaEstimada(new BigDecimal("150.00"));
        cuenta1.setTotalAbonado(BigDecimal.ZERO);
        cuenta1.setCodigoMoneda(MonedasEnum.PEN);

        // Participante 2: Con abonos previos (debe mantenerse congelada por seguridad contable)
        UUID p2Id = UUID.randomUUID();
        ParticipantsEntity p2 = new ParticipantsEntity();
        p2.setId(p2Id);
        p2.setCategoriaTarifa("VIP");

        AccountPayEntity cuenta2 = new AccountPayEntity();
        cuenta2.setId(UUID.randomUUID());
        cuenta2.setParticipante(p2);
        cuenta2.setTarifaCongelada(new BigDecimal("150.00"));
        cuenta2.setTarifaEstimada(new BigDecimal("150.00"));
        cuenta2.setTotalAbonado(new BigDecimal("100.00"));
        cuenta2.setCodigoMoneda(MonedasEnum.PEN);
        p2.setAccountPay(cuenta2);

        when(participantRepository.findByCategoriaTarifaIgnoreCaseAndDeletedAtIsNull("VIP"))
                .thenReturn(List.of(p1, p2));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of(cuenta1));

        tarifaConfigService.eliminarTarifa(tarifaVipId);

        // Verificaciones
        verify(repository).delete(tarifaVip);
        verify(repository).flush();

        // Cuenta 1 (sin abonos): Desbloqueada y reevaluada a tarifa base
        assertNull(cuenta1.getTarifaCongelada(), "La tarifa congelada debe quedar en null (desbloqueada)");
        assertEquals(new BigDecimal("50.00"), cuenta1.getTarifaEstimada(), "La tarifa estimada debe actualizarse al precio base");
        assertEquals(EstadoPagoEnum.PENDIENTE, cuenta1.getEstado());
        assertEquals("GENERAL_BASE", p1.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, p1.getEstadoPago());

        // Cuenta 2 (con abonos): Preservada por seguridad contable
        assertEquals(new BigDecimal("150.00"), cuenta2.getTarifaCongelada(), "La tarifa congelada debe mantenerse");
        assertEquals(new BigDecimal("150.00"), cuenta2.getTarifaEstimada());

        // Verificación de guardado en lote
        verify(participantRepository).saveAll(List.of(p1));
        verify(accountPayRepository).saveAll(List.of(cuenta1));
    }

    @Test
    @DisplayName("Al eliminar una tarifa y no quedar ninguna tarifa base restante, preserva la cuenta vinculada con tarifa reseteada y participante en PENDIENTE")
    void alEliminarTarifa_sinTarifaBaseRestante_preservaCuentaReseteada() {
        when(repository.findById(tarifaVipId)).thenReturn(Optional.of(tarifaVip));
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of());
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.empty());

        UUID p1Id = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);
        p1.setCategoriaTarifa("VIP");
        p1.setEstadoPago(EstadoPagoEnum.PENDIENTE);

        AccountPayEntity cuenta1 = new AccountPayEntity();
        cuenta1.setId(UUID.randomUUID());
        cuenta1.setParticipante(p1);
        cuenta1.setTarifaCongelada(new BigDecimal("150.00"));
        cuenta1.setTarifaEstimada(new BigDecimal("150.00"));
        cuenta1.setTotalAbonado(BigDecimal.ZERO);
        cuenta1.setEstado(EstadoPagoEnum.PENDIENTE);
        p1.setAccountPay(cuenta1);

        when(participantRepository.findByCategoriaTarifaIgnoreCaseAndDeletedAtIsNull("VIP"))
                .thenReturn(List.of(p1));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of(cuenta1));

        tarifaConfigService.eliminarTarifa(tarifaVipId);

        verify(repository).delete(tarifaVip);
        verify(repository).flush();

        assertNull(p1.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, p1.getEstadoPago());
        assertNotNull(p1.getAccountPay());
        assertNull(cuenta1.getTarifaEstimada());
        assertNull(cuenta1.getTarifaCongelada());

        verify(accountPayRepository, never()).deleteAll(anyList());
        verify(accountPayRepository).saveAll(List.of(cuenta1));
        verify(participantRepository).saveAll(List.of(p1));
    }

    @Test
    @DisplayName("Al eliminar una tarifa y no quedar tarifa base, si la cuenta tiene transacciones no la elimina físicamente sino que resetea campos y la preserva")
    void alEliminarTarifa_conTransacciones_noEliminaFisicamenteSinoPreserva() {
        when(repository.findById(tarifaVipId)).thenReturn(Optional.of(tarifaVip));
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of());
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.empty());

        UUID p1Id = UUID.randomUUID();
        UUID cuentaId = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);
        p1.setCategoriaTarifa("VIP");
        p1.setEstadoPago(EstadoPagoEnum.PENDIENTE);

        AccountPayEntity cuenta1 = new AccountPayEntity();
        cuenta1.setId(cuentaId);
        cuenta1.setParticipante(p1);
        cuenta1.setTarifaCongelada(new BigDecimal("150.00"));
        cuenta1.setTarifaEstimada(new BigDecimal("150.00"));
        cuenta1.setTotalAbonado(BigDecimal.ZERO);
        cuenta1.setEstado(EstadoPagoEnum.PENDIENTE);
        p1.setAccountPay(cuenta1);

        when(participantRepository.findByCategoriaTarifaIgnoreCaseAndDeletedAtIsNull("VIP"))
                .thenReturn(List.of(p1));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of(cuenta1));

        tarifaConfigService.eliminarTarifa(tarifaVipId);

        verify(repository).delete(tarifaVip);
        verify(repository).flush();

        verify(accountPayRepository, never()).deleteAll(anyList());
        verify(accountPayRepository).saveAll(List.of(cuenta1));

        assertNull(cuenta1.getTarifaEstimada());
        assertNull(cuenta1.getTarifaCongelada());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuenta1.getEstado());
        assertEquals(cuenta1, p1.getAccountPay());
    }

    @Test
    @DisplayName("Al sincronizar cuentas pendientes, si el participante no tenía cuenta previa y aplica tarifa, la crea y la asocia")
    void alSincronizarCuentas_participanteSinCuenta_creaCuentaDePago() {
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifaBase));
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.of(tarifaBase));

        UUID p1Id = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);

        when(participantRepository.findActivePendingSync()).thenReturn(List.of(p1));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of());

        tarifaConfigService.sincronizarCuentasPendientes();

        assertEquals("GENERAL_BASE", p1.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, p1.getEstadoPago());
        assertNotNull(p1.getAccountPay());
        assertEquals(new BigDecimal("50.00"), p1.getAccountPay().getTarifaEstimada());
        assertNull(p1.getAccountPay().getTarifaCongelada());

        verify(accountPayRepository).saveAll(anyList());
        verify(participantRepository).saveAll(List.of(p1));
    }

    @Test
    @DisplayName("Creación de tarifa con precio > 0 sincroniza cuenta con tarifaEstimada = precio, tarifaCongelada = null y estado PENDIENTE")
    void alCrearTarifa_conPrecioMayorACero_sincronizaCuentaComoPendienteYTarifaCongeladaNull() {
        TarifaRequestDTO dto = new TarifaRequestDTO(
                "VIP",
                Map.of(MonedasEnum.PEN, new BigDecimal("150.00")),
                LocalDate.now(),
                LocalDate.now().plusMonths(1),
                false,
                10,
                List.of(),
                "Tarifa VIP");

        when(repository.save(any(TarifaConfigEntity.class))).thenReturn(tarifaVip);
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifaVip, tarifaBase));
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.of(tarifaBase));

        UUID p1Id = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);
        p1.setCategoriaTarifa("GENERAL");

        AccountPayEntity cuenta1 = new AccountPayEntity();
        cuenta1.setId(UUID.randomUUID());
        cuenta1.setParticipante(p1);
        cuenta1.setTotalAbonado(BigDecimal.ZERO);
        cuenta1.setCodigoMoneda(MonedasEnum.PEN);

        when(participantRepository.findActivePendingSync()).thenReturn(List.of(p1));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of(cuenta1));
        when(tarifaEvaluatorService.evaluarTarifa(eq(p1), anyList())).thenReturn(tarifaVip);

        tarifaConfigService.crearTarifa(dto);

        verify(repository).flush();
        assertEquals("VIP", p1.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, p1.getEstadoPago());
        assertEquals(new BigDecimal("150.00"), cuenta1.getTarifaEstimada());
        assertNull(cuenta1.getTarifaCongelada(), "La tarifa congelada debe permanecer en null hasta el primer abono real");
        assertEquals(EstadoPagoEnum.PENDIENTE, cuenta1.getEstado());

        verify(participantRepository).saveAll(List.of(p1));
        verify(accountPayRepository).saveAll(List.of(cuenta1));
    }

    @Test
    @DisplayName("Creación de tarifa con precio 0.00 (Beca/Cortesía) sincroniza cuenta como EXONERADO con tarifaCongelada 0.00")
    void alCrearTarifa_conPrecioCero_sincronizaCuentaComoExoneradoYTarifaCongeladaCero() {
        TarifaConfigEntity tarifaBeca = new TarifaConfigEntity();
        tarifaBeca.setId(UUID.randomUUID());
        tarifaBeca.setNombre("BECA_COMPLETA");
        tarifaBeca.setPrecios(Map.of(MonedasEnum.PEN, BigDecimal.ZERO));
        tarifaBeca.setEsTarifaBase(false);

        TarifaRequestDTO dto = new TarifaRequestDTO(
                "BECA_COMPLETA",
                Map.of(MonedasEnum.PEN, BigDecimal.ZERO),
                LocalDate.now(),
                LocalDate.now().plusMonths(1),
                false,
                20,
                List.of(),
                "Beca 100%");

        when(repository.save(any(TarifaConfigEntity.class))).thenReturn(tarifaBeca);
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifaBeca, tarifaBase));
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.of(tarifaBase));

        UUID p1Id = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);
        p1.setCategoriaTarifa("GENERAL");

        AccountPayEntity cuenta1 = new AccountPayEntity();
        cuenta1.setId(UUID.randomUUID());
        cuenta1.setParticipante(p1);
        cuenta1.setTotalAbonado(BigDecimal.ZERO);
        cuenta1.setCodigoMoneda(MonedasEnum.PEN);

        when(participantRepository.findActivePendingSync()).thenReturn(List.of(p1));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of(cuenta1));
        when(tarifaEvaluatorService.evaluarTarifa(eq(p1), anyList())).thenReturn(tarifaBeca);

        tarifaConfigService.crearTarifa(dto);

        verify(repository).flush();
        assertEquals("BECA_COMPLETA", p1.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.EXONERADO, p1.getEstadoPago());
        assertEquals(BigDecimal.ZERO, cuenta1.getTarifaEstimada());
        assertEquals(BigDecimal.ZERO, cuenta1.getTarifaCongelada(), "Para tarifas exoneradas/beca 0.00 la tarifa congelada debe ser 0.00");
        assertEquals(EstadoPagoEnum.EXONERADO, cuenta1.getEstado());

        verify(participantRepository).saveAll(List.of(p1));
        verify(accountPayRepository).saveAll(List.of(cuenta1));
    }

    @Test
    @DisplayName("Cuentas con abonos previos se preservan intactas sin ser tocadas por el batch de sincronización")
    void alSincronizarCuentas_preservaCuentasConAbonosPreviosSinModificarlas() {
        TarifaRequestDTO dto = new TarifaRequestDTO(
                "VIP",
                Map.of(MonedasEnum.PEN, new BigDecimal("150.00")),
                LocalDate.now(),
                LocalDate.now().plusMonths(1),
                false,
                10,
                List.of(),
                "Tarifa VIP");

        when(repository.save(any(TarifaConfigEntity.class))).thenReturn(tarifaVip);
        when(repository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifaVip, tarifaBase));
        when(repository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.of(tarifaBase));

        // Participante 1: Sin abonos (debe actualizarse)
        UUID p1Id = UUID.randomUUID();
        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(p1Id);
        p1.setCategoriaTarifa("GENERAL");

        AccountPayEntity cuenta1 = new AccountPayEntity();
        cuenta1.setId(UUID.randomUUID());
        cuenta1.setParticipante(p1);
        cuenta1.setTotalAbonado(BigDecimal.ZERO);
        cuenta1.setCodigoMoneda(MonedasEnum.PEN);

        // Participante 2: Con abono previo (debe mantenerse intacto)
        UUID p2Id = UUID.randomUUID();
        ParticipantsEntity p2 = new ParticipantsEntity();
        p2.setId(p2Id);
        p2.setCategoriaTarifa("REGULAR");
        p2.setEstadoPago(EstadoPagoEnum.PARCIAL);

        AccountPayEntity cuenta2 = new AccountPayEntity();
        cuenta2.setId(UUID.randomUUID());
        cuenta2.setParticipante(p2);
        cuenta2.setTarifaEstimada(new BigDecimal("100.00"));
        cuenta2.setTarifaCongelada(new BigDecimal("100.00"));
        cuenta2.setTotalAbonado(new BigDecimal("50.00"));
        cuenta2.setEstado(EstadoPagoEnum.PARCIAL);
        cuenta2.setCodigoMoneda(MonedasEnum.PEN);

        when(participantRepository.findActivePendingSync()).thenReturn(List.of(p1));
        when(accountPayRepository.findAllByTotalAbonadoZero()).thenReturn(List.of(cuenta1));
        when(tarifaEvaluatorService.evaluarTarifa(eq(p1), anyList())).thenReturn(tarifaVip);

        tarifaConfigService.crearTarifa(dto);

        // Verificaciones para P1 / Cuenta1
        assertEquals("VIP", p1.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, p1.getEstadoPago());
        assertEquals(new BigDecimal("150.00"), cuenta1.getTarifaEstimada());
        assertNull(cuenta1.getTarifaCongelada());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuenta1.getEstado());

        // Verificaciones para P2 / Cuenta2: no deben ser tocados
        assertEquals("REGULAR", p2.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PARCIAL, p2.getEstadoPago());
        assertEquals(new BigDecimal("100.00"), cuenta2.getTarifaEstimada());
        assertEquals(new BigDecimal("100.00"), cuenta2.getTarifaCongelada());
        assertEquals(new BigDecimal("50.00"), cuenta2.getTotalAbonado());
        assertEquals(EstadoPagoEnum.PARCIAL, cuenta2.getEstado());

        // Se persiste en lote únicamente a P1 y Cuenta1
        verify(participantRepository).saveAll(List.of(p1));
        verify(accountPayRepository).saveAll(List.of(cuenta1));
    }
}
