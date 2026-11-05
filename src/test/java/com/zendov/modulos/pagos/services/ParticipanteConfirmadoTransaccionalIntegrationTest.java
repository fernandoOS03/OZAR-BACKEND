package com.zendov.modulos.pagos.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.notificaciones.services.PlantillaNotificacionService;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MetodoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import software.amazon.awssdk.services.ses.SesClient;

@SpringBootTest
@Import(ParticipanteConfirmadoTransaccionalIntegrationTest.TestTxConfig.class)
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "multitenancy.migrate-all-on-startup=false",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/dummy",
        "spring.datasource.username=dummy",
        "spring.datasource.password=dummy",
        "aws_region=us-east-1",
        "aws_access_key_id=dummy",
        "aws_secret_access_key=dummy",
        "aws.ses.sender-email=test@example.com",
        "cloudflare.r2.bucket-name=dummy",
        "cloudflare.r2.account-id=dummy",
        "cloudflare.r2.access-key=dummy",
        "cloudflare.r2.secret-key=dummy",
        "cloudflare.r2.endpoint=https://dummy.r2.cloudflarestorage.com",
        "cloudflare.r2.public-url=https://dummy.r2.dev",
        "frontend.url.registro.viaje=https://dummy.com",
        "jwt.secretString.key=mySecretKeyForTestingPurposesThatIsLongEnough1234567890",
        "cors.allowed-origins=*",
        "registration-token.secret=mySecretKeyForTestingPurposesThatIsLongEnough1234567890"
})
class ParticipanteConfirmadoTransaccionalIntegrationTest {

    private static final String TENANT_TEST = "tenant_test";

    @TestConfiguration
    static class TestTxConfig {
        @Bean
        @Primary
        public PlatformTransactionManager transactionManager() {
            return new AbstractPlatformTransactionManager() {
                @Override
                protected Object doGetTransaction() {
                    return new Object();
                }

                @Override
                protected void doBegin(Object transaction, TransactionDefinition definition) {
                }

                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                }

                @Override
                protected void doRollback(DefaultTransactionStatus status) {
                }
            };
        }
    }

    @MockBean
    private DataSource dataSource;

    @MockBean
    private TenantMigrationService tenantMigrationService;

    @MockBean
    private TarifaConfigRepository tarifaConfigRepository;

    @MockBean
    private AccountPayRepository accountPayRepository;

    @MockBean
    private TransaccionRepository transaccionRepository;

    @MockBean
    private ParticipantRepository participantRepository;

    @MockBean
    private EventoRepository eventoRepository;

    @MockBean
    private EventConfigurationRepository eventConfigurationRepository;

    @MockBean
    private PlantillaNotificacionRepository plantillaNotificacionRepository;

    @MockBean
    private BoletoService boletoService;

    @MockBean
    private SesClient sesClient;

    @SpyBean
    private PlantillaNotificacionService plantillaNotificacionService;

    @Autowired
    private PayService payService;

    private UUID participanteId;
    private UUID eventoId;
    private UUID cuentaId;
    private EventoEntity evento;
    private EventConfiguration eventConfiguration;
    private ParticipantsEntity participante;
    private AccountPayEntity cuenta;
    private AbonoRequestDTO abonoRequestDTO;

    @BeforeEach
    void setUp() {
        reset(plantillaNotificacionService);
        TenantContext.setCurrentTenant(TENANT_TEST);

        participanteId = UUID.randomUUID();
        eventoId = UUID.randomUUID();
        cuentaId = UUID.randomUUID();

        evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setNombre("Retiro Espiritual 2026");
        evento.setTenantId(TENANT_TEST);

        eventConfiguration = EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(true)
                .viajesActivo(false)
                .hotelesActivo(true) // Habilitado para requerir logística y quedar en CONFIRMADO
                .gruposActivo(false)
                .fotochecksActivo(false)
                .boletosActivo(true)
                .notificacionesActivo(true)
                .build();
        evento.setConfiguration(eventConfiguration);

        participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.INSCRITO);
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE); // Logística pendiente
        participante.setRespuestasDinamicas(new HashMap<>(Map.of(
                "nombres", "Carlos",
                "apellidos", "Santana",
                "email", "carlos.santana@example.com")));

        cuenta = new AccountPayEntity();
        cuenta.setId(cuentaId);
        cuenta.setVersion(0L);
        cuenta.setParticipante(participante);
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setTarifaCongelada(new BigDecimal("100.00"));
        cuenta.setTotalAbonado(new BigDecimal("0.00"));
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);

        abonoRequestDTO = new AbonoRequestDTO(
                cuentaId,
                new BigDecimal("100.00"),
                "PEN",
                MetodoPagoEnum.TRANSFERENCIA_BANCARIA,
                "BCP",
                "OP-123456");

        when(accountPayRepository.findById(cuentaId)).thenReturn(Optional.of(cuenta));
        when(accountPayRepository.findByParticipanteId(participanteId)).thenReturn(Optional.of(cuenta));
        when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(participantRepository.save(any(ParticipantsEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(eventoRepository.findByTenantId(TENANT_TEST)).thenReturn(Optional.of(evento));

        when(eventConfigurationRepository.findByEventoId(eventoId)).thenReturn(Optional.of(eventConfiguration));

        PlantillaNotificacionEntity plantillaConfirmacion = PlantillaNotificacionEntity.builder()
                .id(UUID.randomUUID())
                .activa(true)
                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .asunto("Confirmación de inscripción")
                .cuerpo("<p>Hola {{nombres}}, tu inscripción está confirmada.</p>")
                .build();

        PlantillaNotificacionEntity plantillaBoleto = PlantillaNotificacionEntity.builder()
                .id(UUID.randomUUID())
                .activa(true)
                .tipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .asunto("Tu boleto para el evento")
                .cuerpo("<p>Hola {{nombres}}, adjuntamos tu boleto QR.</p>")
                .adjuntarBoleto(true)
                .build();

        when(plantillaNotificacionRepository.findByTipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL))
                .thenReturn(List.of(plantillaConfirmacion));

        when(plantillaNotificacionRepository.findByTipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO))
                .thenReturn(List.of(plantillaBoleto));

        when(boletoService.generarPdfParticipante(any(UUID.class))).thenReturn(new byte[] { 1, 2, 3 });
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Test 1: Rollback transaccional - Registro de pago que completa tarifa pero falla antes de commit no despacha notificaciones ni boletos")
    void registroPagoConRollbackNoEjecutaServicioNotificacion() throws Exception {
        // Simulamos fallo forzado antes del commit de la transacción en el repositorio
        when(accountPayRepository.save(any(AccountPayEntity.class)))
                .thenThrow(new RuntimeException("Fallo forzado en base de datos antes del commit"));

        // Se ejecuta el pago y se espera la excepción antes del commit
        assertThrows(RuntimeException.class, () -> {
            payService.registrarNuevoAbono(abonoRequestDTO);
        });

        // Espera de seguridad para certificar que ningún worker asíncrono despachó
        // notificaciones
        Thread.sleep(500);

        // Verificación obligatoria: PlantillaNotificacionService (SpyBean) JAMÁS fue
        // ejecutado
        verify(plantillaNotificacionService, never()).resolverYEnviar(any(), any(), any());
        verify(sesClient, never()).sendEmail(any(software.amazon.awssdk.services.ses.model.SendEmailRequest.class));
        verify(boletoService, never()).generarPdfParticipante(any(UUID.class));
        verify(sesClient, never()).sendRawEmail(any(software.amazon.awssdk.services.ses.model.SendRawEmailRequest.class));
    }

    @Test
    @DisplayName("Test 2: Commit exitoso - Participante transiciona a CONFIRMADO y despacha notificación post-commit en TenantContext correcto")
    void registroPagoConCommitExitosoTransicionaAConfirmadoYDespachaPostCommitConTenantContext() {
        AtomicReference<String> tenantEnDespacho = new AtomicReference<>();

        doAnswer(invocation -> {
            tenantEnDespacho.set(TenantContext.getCurrentTenant());
            return invocation.callRealMethod();
        }).when(plantillaNotificacionService).resolverYEnviar(eq(TipoDisparadorEnum.CONFIRMACION_FINAL), any(), any());

        // Ejecución con commit exitoso
        payService.registrarNuevoAbono(abonoRequestDTO);

        // 1. Verificación: El participante quedó en CONFIRMADO y su pago COMPLETADO
        assertThat(participante.getEstadoGeneral()).isEqualTo(EstadoGeneralEnum.CONFIRMADO);
        assertThat(participante.getEstadoPago()).isEqualTo(EstadoPagoEnum.COMPLETADO);

        // 2. Verificación: Se ejecutó resolverYEnviar post-commit para
        // CONFIRMACION_FINAL
        verify(plantillaNotificacionService, timeout(5000))
                .resolverYEnviar(eq(TipoDisparadorEnum.CONFIRMACION_FINAL), any(), any());

        // 3. Verificación: El evento se procesó en el contexto del tenant correcto
        assertThat(tenantEnDespacho.get()).isEqualTo(TENANT_TEST);
    }
}
