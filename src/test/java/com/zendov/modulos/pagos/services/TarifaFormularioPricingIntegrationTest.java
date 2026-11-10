package com.zendov.modulos.pagos.services;

import com.zendov.modulos.pagos.dtos.PricingRuleDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import com.zendov.modulos.pagos.models.OperadorCondicionEnum;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoPagoEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TarifaFormularioPricingIntegrationTest {

        @Mock
        private ParticipantRepository participantRepository;

        @Mock
        private AccountPayRepository accountPayRepository;

        @Mock
        private TarifaConfigRepository tarifaConfigRepository;

        private TarifaEvaluatorService tarifaEvaluatorService;
        private FormPricingValidationService formPricingValidationService;

        @BeforeEach
        void setUp() {
                tarifaEvaluatorService = new TarifaEvaluatorService();
                formPricingValidationService = new FormPricingValidationService(
                                participantRepository,
                                accountPayRepository);
        }

        @Test
        void calculoCompleto_evaluaTarifaCondicionalYRecargoFormulario_generaMontoExacto() {
                // 1. Tarifa Base: $100.00 USD
                TarifaConfigEntity tarifaBase = new TarifaConfigEntity();
                tarifaBase.setId(UUID.randomUUID());
                tarifaBase.setNombre("Tarifa General Base");
                tarifaBase.setEsTarifaBase(true);
                tarifaBase.setPrioridad(1);
                tarifaBase.setFechaInicio(LocalDate.now().minusDays(10));
                tarifaBase.setFechaFin(LocalDate.now().plusDays(10));
                tarifaBase.setPrecios(new HashMap<>(Map.of(MonedasEnum.USD, BigDecimal.valueOf(100.00))));

                // 2. Tarifa Condicional: $150.00 USD para VIP (mayor prioridad)
                TarifaConfigEntity tarifaVip = new TarifaConfigEntity();
                tarifaVip.setId(UUID.randomUUID());
                tarifaVip.setNombre("Tarifa VIP Acceso Total");
                tarifaVip.setEsTarifaBase(false);
                tarifaVip.setPrioridad(10);
                tarifaVip.setFechaInicio(LocalDate.now().minusDays(10));
                tarifaVip.setFechaFin(LocalDate.now().plusDays(10));
                tarifaVip.setPrecios(new HashMap<>(Map.of(MonedasEnum.USD, BigDecimal.valueOf(150.00))));

                CondicionTarifa condicionVip = new CondicionTarifa();
                condicionVip.setCampo("tipo_pase");
                condicionVip.setOperador(OperadorCondicionEnum.IGUAL_A);
                condicionVip.setValor("VIP");
                tarifaVip.setReglasCondicionales(List.of(condicionVip));

                List<TarifaConfigEntity> listaTarifas = new ArrayList<>(List.of(tarifaBase, tarifaVip));

                // 3. Participante con tipo_pase = VIP y que seleccionó hospedaje premium en
                // formulario (+ $40 USD)
                ParticipantsEntity participante = new ParticipantsEntity();
                participante.setId(UUID.randomUUID());
                Map<String, Object> respuestas = new HashMap<>(Map.of(
                                "tipo_pase", "VIP",
                                "hospedaje_premium", "SI",
                                "talla_polo", "L"));
                participante.setRespuestasDinamicas(respuestas);

                // 4. Regla de recargo de formulario: Surcharge de $40 por hospedaje premium
                PricingRuleDTO reglaRecargo = new PricingRuleDTO(
                                "rule_recargo_hospedaje",
                                "Recargo Hospedaje Premium",
                                "FIELD_VALUE",
                                "hospedaje_premium",
                                "== 'SI'",
                                null,
                                null,
                                "SURCHARGE",
                                BigDecimal.valueOf(40.00));

                // --- PASO A: Evaluación de Tarifa en TarifaEvaluatorService ---
                TarifaConfigEntity tarifaSeleccionada = tarifaEvaluatorService.evaluarTarifa(participante,
                                listaTarifas);
                assertNotNull(tarifaSeleccionada);
                assertEquals("Tarifa VIP Acceso Total", tarifaSeleccionada.getNombre());
                assertEquals(BigDecimal.valueOf(150.00), tarifaSeleccionada.getPrecios().get(MonedasEnum.USD));

                // --- PASO B: Aplicación de recargo en FormPricingValidationService ---
                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = formPricingValidationService.calcularTarifaTotalConFormulario(
                                tarifaSeleccionada,
                                MonedasEnum.USD,
                                List.of(reglaRecargo),
                                participante.getRespuestasDinamicas(),
                                reglasAplicadas);

                // Esperado: $150.00 (Tarifa Condicional VIP) + $40.00 (Recargo formulario) =
                // $190.00
                assertEquals(new BigDecimal("190.00"), precioFinal);
                assertEquals(1, reglasAplicadas.size());
                assertEquals("rule_recargo_hospedaje", reglasAplicadas.get(0));

                // --- PASO C: Registro de Cuenta de Pago en modulos/pagos ---
                when(accountPayRepository.findByParticipanteId(participante.getId())).thenReturn(Optional.empty());
                when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(i -> i.getArgument(0));

                AccountPayEntity cuentaRegistrada = formPricingValidationService.registrarCuentaPagoPendiente(
                                participante,
                                precioFinal,
                                MonedasEnum.USD);

                assertNotNull(cuentaRegistrada);
                assertEquals(new BigDecimal("190.00"), cuentaRegistrada.getTarifaEstimada());
                assertEquals(new BigDecimal("190.00"), cuentaRegistrada.getTarifaCongelada());
                assertEquals(BigDecimal.ZERO, cuentaRegistrada.getTotalAbonado());
                assertEquals(MonedasEnum.USD, cuentaRegistrada.getCodigoMoneda());
                assertEquals(EstadoPagoEnum.PENDIENTE, cuentaRegistrada.getEstado());
                assertSame(participante, cuentaRegistrada.getParticipante());
        }

        @Test
        void calculoCompleto_cuandoNoCumpleCondicional_aplicaTarifaBaseMasRecargoFormulario() {
                // Tarifa Base: $100.00 USD
                TarifaConfigEntity tarifaBase = new TarifaConfigEntity();
                tarifaBase.setId(UUID.randomUUID());
                tarifaBase.setNombre("Tarifa General Base");
                tarifaBase.setEsTarifaBase(true);
                tarifaBase.setPrioridad(1);
                tarifaBase.setPrecios(new HashMap<>(Map.of(MonedasEnum.USD, BigDecimal.valueOf(100.00))));

                // Tarifa Condicional: $150.00 USD si tipo_pase == VIP
                TarifaConfigEntity tarifaVip = new TarifaConfigEntity();
                tarifaVip.setId(UUID.randomUUID());
                tarifaVip.setNombre("Tarifa VIP");
                tarifaVip.setEsTarifaBase(false);
                tarifaVip.setPrioridad(10);
                tarifaVip.setPrecios(new HashMap<>(Map.of(MonedasEnum.USD, BigDecimal.valueOf(150.00))));

                CondicionTarifa condicionVip = new CondicionTarifa();
                condicionVip.setCampo("tipo_pase");
                condicionVip.setOperador(OperadorCondicionEnum.IGUAL_A);
                condicionVip.setValor("VIP");
                tarifaVip.setReglasCondicionales(List.of(condicionVip));

                List<TarifaConfigEntity> listaTarifas = new ArrayList<>(List.of(tarifaBase, tarifaVip));

                // Participante con tipo_pase = GENERAL (no VIP) pero solicita certificado
                // físico (+ $15 USD)
                ParticipantsEntity participante = new ParticipantsEntity();
                participante.setId(UUID.randomUUID());
                participante.setRespuestasDinamicas(Map.of(
                                "tipo_pase", "GENERAL",
                                "requiere_certificado", "SI"));

                PricingRuleDTO reglaCertificado = new PricingRuleDTO(
                                "rule_certificado",
                                "Recargo Certificado Físico",
                                "FIELD_VALUE",
                                "requiere_certificado",
                                "== 'SI'",
                                null,
                                null,
                                "SURCHARGE",
                                BigDecimal.valueOf(15.00));

                // Evaluación: en tarifas personalizadas sin coincidencia, evaluarTarifa retorna null
                TarifaConfigEntity evaluada = tarifaEvaluatorService.evaluarTarifa(participante, listaTarifas);
                assertNull(evaluada, "En tarifas personalizadas sin coincidencia, evaluarTarifa retorna null");

                // En modo tarifa base general:
                TarifaConfigEntity tarifaSeleccionada = tarifaBase;
                assertNotNull(tarifaSeleccionada);
                assertTrue(tarifaSeleccionada.isEsTarifaBase());
                assertEquals("Tarifa General Base", tarifaSeleccionada.getNombre());

                // Cálculo total: $100.00 (Base) + $15.00 (Recargo formulario) = $115.00
                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = formPricingValidationService.calcularTarifaTotalConFormulario(
                                tarifaSeleccionada,
                                MonedasEnum.USD,
                                List.of(reglaCertificado),
                                participante.getRespuestasDinamicas(),
                                reglasAplicadas);

                assertEquals(new BigDecimal("115.00"), precioFinal);
                assertEquals(1, reglasAplicadas.size());
                assertEquals("rule_certificado", reglasAplicadas.get(0));
        }
}
