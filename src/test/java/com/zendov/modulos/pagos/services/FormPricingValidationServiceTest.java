package com.zendov.modulos.pagos.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.pagos.dtos.FormularioCalculoResponseDTO;
import com.zendov.modulos.pagos.dtos.FormularioSubmissionDTO;
import com.zendov.modulos.pagos.dtos.PricingRuleDTO;
import com.zendov.modulos.pagos.dtos.PricingRulesConfigDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoPagoEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Year;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FormPricingValidationServiceTest {

        @Mock
        private ParticipantRepository participantRepository;

        @Mock
        private AccountPayRepository accountPayRepository;

        @InjectMocks
        private FormPricingValidationService validationService;

        private ObjectMapper objectMapper;
        private final int currentYear = Year.now().getValue();

        @BeforeEach
        void setUp() {
                objectMapper = new ObjectMapper();
        }

        @Test
        void recalcularPrecioFinal_aplicaDescuentoPorcentajeCorrectamente() {
                PricingRuleDTO rule = new PricingRuleDTO(
                                "rule_menor",
                                "Descuento Menores de 18",
                                "AGE",
                                "anioNacimiento",
                                "< 18",
                                "CURRENT_YEAR_MINUS_VALUE",
                                currentYear,
                                "PERCENTAGE_DISCOUNT",
                                BigDecimal.valueOf(20) // 20%
                );

                PricingRulesConfigDTO config = new PricingRulesConfigDTO(
                                BigDecimal.valueOf(100.00),
                                "USD",
                                List.of(rule));

                int birthYearMinor = currentYear - 16; // 16 años
                Map<String, Object> respuestas = Map.of("anioNacimiento", birthYearMinor);

                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = validationService.recalcularPrecioFinal(config, respuestas, reglasAplicadas);

                assertEquals(new BigDecimal("80.00"), precioFinal);
                assertEquals(1, reglasAplicadas.size());
                assertEquals("rule_menor", reglasAplicadas.get(0));
        }

        @Test
        void recalcularPrecioFinal_noAplicaDescuentoSiCondicionNoSeCumple() {
                PricingRuleDTO rule = new PricingRuleDTO(
                                "rule_menor",
                                "Descuento Menores de 18",
                                "AGE",
                                "anioNacimiento",
                                "< 18",
                                "CURRENT_YEAR_MINUS_VALUE",
                                currentYear,
                                "PERCENTAGE_DISCOUNT",
                                BigDecimal.valueOf(20));

                PricingRulesConfigDTO config = new PricingRulesConfigDTO(
                                BigDecimal.valueOf(100.00),
                                "USD",
                                List.of(rule));

                int birthYearAdult = currentYear - 25; // 25 años
                Map<String, Object> respuestas = Map.of("anioNacimiento", birthYearAdult);

                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = validationService.recalcularPrecioFinal(config, respuestas, reglasAplicadas);

                assertEquals(new BigDecimal("100.00"), precioFinal);
                assertTrue(reglasAplicadas.isEmpty());
        }

        @Test
        void recalcularPrecioFinal_aplicaRecargoFijoCorrectamente() {
                PricingRuleDTO rule = new PricingRuleDTO(
                                "rule_taller",
                                "Recargo Taller Avanzado",
                                "FIELD_VALUE",
                                "taller_avanzado",
                                "== 'SI'",
                                null,
                                null,
                                "SURCHARGE",
                                BigDecimal.valueOf(35.00));

                PricingRulesConfigDTO config = new PricingRulesConfigDTO(
                                BigDecimal.valueOf(100.00),
                                "USD",
                                List.of(rule));

                Map<String, Object> respuestas = Map.of("taller_avanzado", "SI");
                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = validationService.recalcularPrecioFinal(config, respuestas, reglasAplicadas);

                assertEquals(new BigDecimal("135.00"), precioFinal);
                assertEquals(1, reglasAplicadas.size());
                assertEquals("rule_taller", reglasAplicadas.get(0));
        }

        @Test
        void recalcularPrecioFinal_aplicaRecargoPorcentualCorrectamente() {
                PricingRuleDTO rule = new PricingRuleDTO(
                                "rule_recargo_porcentual",
                                "Recargo 10% Materiales",
                                "FIELD_VALUE",
                                "requiere_materiales",
                                "== 'SI'",
                                null,
                                null,
                                "PERCENTAGE_SURCHARGE",
                                BigDecimal.valueOf(10));

                PricingRulesConfigDTO config = new PricingRulesConfigDTO(
                                BigDecimal.valueOf(200.00),
                                "USD",
                                List.of(rule));

                Map<String, Object> respuestas = Map.of("requiere_materiales", "SI");
                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = validationService.recalcularPrecioFinal(config, respuestas, reglasAplicadas);

                assertEquals(new BigDecimal("220.00"), precioFinal);
                assertEquals(1, reglasAplicadas.size());
                assertEquals("rule_recargo_porcentual", reglasAplicadas.get(0));
        }

        @Test
        void recalcularPrecioFinal_aplicaOverridePrice() {
                PricingRuleDTO rule = new PricingRuleDTO(
                                "rule_beca",
                                "Beca Completa",
                                "FIELD_VALUE",
                                "beca",
                                "== 'TOTAL'",
                                null,
                                null,
                                "OVERRIDE_PRICE",
                                BigDecimal.valueOf(0.00));

                PricingRulesConfigDTO config = new PricingRulesConfigDTO(
                                BigDecimal.valueOf(150.00),
                                "USD",
                                List.of(rule));

                Map<String, Object> respuestas = Map.of("beca", "TOTAL");
                List<String> reglasAplicadas = new ArrayList<>();
                BigDecimal precioFinal = validationService.recalcularPrecioFinal(config, respuestas, reglasAplicadas);

                assertEquals(new BigDecimal("0.00"), precioFinal);
                assertEquals(1, reglasAplicadas.size());
        }

        @Test
        void filtrarRespuestasCondicionales_descartaCamposCuyoTriggerNoCoincide() {
                // Campo Padre: tiene_alergia (RADIO: SI/NO)
                FormularioCampoEntity campoPadre = FormularioCampoEntity.builder()
                                .llave("tiene_alergia")
                                .etiqueta("¿Tiene alergia?")
                                .tipo(TipoCampoEnum.RADIO)
                                .requerido(true)
                                .build();

                // Campo Hijo: detalle_alergia (dependsOn: tiene_alergia, triggerValue: "SI")
                ObjectNode reglasHijo = objectMapper.createObjectNode();
                reglasHijo.put("dependsOn", "tiene_alergia");
                reglasHijo.put("triggerValue", "SI");

                FormularioCampoEntity campoHijo = FormularioCampoEntity.builder()
                                .llave("detalle_alergia")
                                .etiqueta("Detalle de alergia")
                                .tipo(TipoCampoEnum.TEXT)
                                .requerido(true)
                                .reglasValidacion(reglasHijo)
                                .build();

                List<FormularioCampoEntity> campos = List.of(campoPadre, campoHijo);

                // El padre es "NO", pero intentan enviar detalle_alergia
                Map<String, Object> respuestasEnviadas = Map.of(
                                "tiene_alergia", "NO",
                                "detalle_alergia", "Penicilina");

                Map<String, Object> validas = validationService.filtrarRespuestasCondicionales(campos,
                                respuestasEnviadas);

                assertTrue(validas.containsKey("tiene_alergia"));
                assertFalse(validas.containsKey("detalle_alergia"),
                                "El campo hijo debe ser descartado cuando el trigger no coincide");
        }

        @Test
        void filtrarRespuestasCondicionales_lanzaExcepcionSiHijoRequeridoEstaVacio() {
                ObjectNode reglasHijo = objectMapper.createObjectNode();
                reglasHijo.put("dependsOn", "tiene_alergia");
                reglasHijo.put("triggerValue", "SI");

                FormularioCampoEntity campoHijo = FormularioCampoEntity.builder()
                                .llave("detalle_alergia")
                                .etiqueta("Detalle de alergia")
                                .tipo(TipoCampoEnum.TEXT)
                                .requerido(true)
                                .reglasValidacion(reglasHijo)
                                .build();

                List<FormularioCampoEntity> campos = List.of(campoHijo);

                // El padre cumple la condición, pero el hijo requerido no se envía
                Map<String, Object> respuestas = Map.of("tiene_alergia", "SI");

                assertThrows(BadRequestException.class,
                                () -> validationService.filtrarRespuestasCondicionales(campos, respuestas));
        }

        @Test
        void procesarEnvioYGenerarCobroPendiente_persisteCuentaEnEstadoPendiente_eIgnoraPrecioCliente() {
                UUID participanteId = UUID.randomUUID();
                ParticipantsEntity participante = new ParticipantsEntity();
                participante.setId(participanteId);

                when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
                when(accountPayRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());
                when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(i -> {
                        AccountPayEntity c = i.getArgument(0);
                        c.setId(UUID.randomUUID());
                        return c;
                });

                // Configuración con regla de estudiante: $15 descuento fijo sobre base $100
                PricingRuleDTO rule = new PricingRuleDTO(
                                "rule_estudiante",
                                "Descuento Estudiante",
                                "FIELD_VALUE",
                                "ocupacion",
                                "== 'ESTUDIANTE'",
                                null,
                                null,
                                "FIXED_DISCOUNT",
                                BigDecimal.valueOf(15));

                PricingRulesConfigDTO pricingConfig = new PricingRulesConfigDTO(
                                BigDecimal.valueOf(100.00),
                                "USD",
                                List.of(rule));

                // El cliente envía que su precio estimado es $0.00 (tampering)
                FormularioSubmissionDTO submission = new FormularioSubmissionDTO(
                                participanteId,
                                Map.of("ocupacion", "ESTUDIANTE"),
                                BigDecimal.ZERO);

                FormularioCalculoResponseDTO resultado = validationService.procesarEnvioYGenerarCobroPendiente(
                                submission,
                                Collections.emptyList(),
                                pricingConfig);

                // Validación del resultado
                assertNotNull(resultado);
                assertEquals(new BigDecimal("85.00"), resultado.precioFinal());
                assertEquals("PENDIENTE", resultado.estadoPago());

                // Verificación de lo guardado en el repositorio de pagos
                ArgumentCaptor<AccountPayEntity> captor = ArgumentCaptor.forClass(AccountPayEntity.class);
                verify(accountPayRepository).save(captor.capture());

                AccountPayEntity cuentaGuardada = captor.getValue();
                assertEquals(EstadoPagoEnum.PENDIENTE, cuentaGuardada.getEstado());
                assertEquals(new BigDecimal("85.00"), cuentaGuardada.getTarifaEstimada());
                assertEquals(new BigDecimal("85.00"), cuentaGuardada.getTarifaCongelada());
                assertEquals(BigDecimal.ZERO, cuentaGuardada.getTotalAbonado());
                assertEquals(MonedasEnum.USD, cuentaGuardada.getCodigoMoneda());
        }
}
