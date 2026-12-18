package com.zendov.modulos.pagos.services;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import com.zendov.modulos.pagos.models.OperadorCondicionEnum;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;

class TarifaEvaluatorServiceTest {

    private TarifaEvaluatorService evaluatorService;

    @BeforeEach
    void setUp() {
        evaluatorService = new TarifaEvaluatorService();
    }

    @Test
    void evaluarTarifa_coincideRegla_retornaTarifaCorrespondiente() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of("pais", "Peru", "edad", "25"));

        TarifaConfigEntity tarifaEspecial = new TarifaConfigEntity();
        tarifaEspecial.setNombre("Tarifa Peru");
        tarifaEspecial.setPrioridad(10);
        tarifaEspecial.setEsTarifaBase(false);
        tarifaEspecial.setReglasCondicionales(List.of(
                new CondicionTarifa("pais", OperadorCondicionEnum.IGUAL_A, "Peru")));

        TarifaConfigEntity tarifaBase = new TarifaConfigEntity();
        tarifaBase.setNombre("Tarifa Base");
        tarifaBase.setPrioridad(1);
        tarifaBase.setEsTarifaBase(true);

        List<TarifaConfigEntity> tarifas = new ArrayList<>(List.of(tarifaBase, tarifaEspecial));

        TarifaConfigEntity resultado = evaluatorService.evaluarTarifa(participante, tarifas);

        assertNotNull(resultado);
        assertEquals("Tarifa Peru", resultado.getNombre());
    }

    @Test
    void evaluarTarifa_noCoincideRegla_retornaNull() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of("pais", "Chile"));

        TarifaConfigEntity tarifaEspecial = new TarifaConfigEntity();
        tarifaEspecial.setNombre("Tarifa Peru");
        tarifaEspecial.setPrioridad(10);
        tarifaEspecial.setEsTarifaBase(false);
        tarifaEspecial.setReglasCondicionales(List.of(
                new CondicionTarifa("pais", OperadorCondicionEnum.IGUAL_A, "Peru")));

        List<TarifaConfigEntity> tarifas = new ArrayList<>(List.of(tarifaEspecial));

        TarifaConfigEntity resultado = evaluatorService.evaluarTarifa(participante, tarifas);

        assertNull(resultado, "En tarifas personalizadas, si no cumple la regla debe retornar null sin forzar tarifa base");
    }

    @Test
    void evaluarTarifa_comparacionNumericaInvalida_retornaNullYSeguroSinLanzarExcepcion() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of("edad", "no-es-numero"));

        TarifaConfigEntity tarifa = new TarifaConfigEntity();
        tarifa.setNombre("Tarifa Adultos");
        tarifa.setPrioridad(5);
        tarifa.setEsTarifaBase(false);
        tarifa.setReglasCondicionales(List.of(
                new CondicionTarifa("edad", OperadorCondicionEnum.MAYOR_QUE, "18")));

        List<TarifaConfigEntity> tarifas = new ArrayList<>(List.of(tarifa));

        TarifaConfigEntity resultado = evaluatorService.evaluarTarifa(participante, tarifas);
        assertNull(resultado);
    }

    @Test
    void evaluarTarifa_sinTarifaBaseYNoCoincideRegla_retornaNull() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of("pais", "Chile"));

        TarifaConfigEntity tarifaEspecial = new TarifaConfigEntity();
        tarifaEspecial.setNombre("Tarifa Peru");
        tarifaEspecial.setPrioridad(10);
        tarifaEspecial.setEsTarifaBase(false);
        tarifaEspecial.setReglasCondicionales(List.of(
                new CondicionTarifa("pais", OperadorCondicionEnum.IGUAL_A, "Peru")));

        List<TarifaConfigEntity> tarifas = List.of(tarifaEspecial);

        TarifaConfigEntity resultado = evaluatorService.evaluarTarifa(participante, tarifas);
        assertNull(resultado, "Si ninguna regla cumple y no hay tarifa base, debe retornar estrictamente null");
    }

    @Test
    void evaluarTarifa_edadCalculadaDesdeFechaNacimiento_coincide() {
        ParticipantsEntity participante = new ParticipantsEntity();
        // Alguien nacido hace 20 años
        String fechaNacimiento = java.time.LocalDate.now().minusYears(20).toString();
        participante.setRespuestasDinamicas(Map.of("fecha_nacimiento", fechaNacimiento, "genero", "FEMENINO"));

        TarifaConfigEntity tarifaJovenesMujeres = new TarifaConfigEntity();
        tarifaJovenesMujeres.setNombre("Jóvenes Mujeres");
        tarifaJovenesMujeres.setPrioridad(10);
        tarifaJovenesMujeres.setEsTarifaBase(false);

        CondicionTarifa reglaEdadMin = CondicionTarifa.builder()
                .campo("fecha_nacimiento")
                .operador(OperadorCondicionEnum.MAYOR_O_IGUAL_QUE)
                .valor("18")
                .tipoRegla(com.zendov.modulos.pagos.enums.TipoReglaTarifaEnum.EDAD_CALCULADA)
                .build();

        CondicionTarifa reglaEdadMax = CondicionTarifa.builder()
                .campo("fecha_nacimiento")
                .operador(OperadorCondicionEnum.MENOR_O_IGUAL_QUE)
                .valor("29")
                .tipoRegla(com.zendov.modulos.pagos.enums.TipoReglaTarifaEnum.EDAD_CALCULADA)
                .build();

        CondicionTarifa reglaGenero = new CondicionTarifa("genero", OperadorCondicionEnum.IGUAL_A, "FEMENINO");

        tarifaJovenesMujeres.setReglasCondicionales(List.of(reglaEdadMin, reglaEdadMax, reglaGenero));

        TarifaConfigEntity resultado = evaluatorService.evaluarTarifa(participante, List.of(tarifaJovenesMujeres));
        assertNotNull(resultado);
        assertEquals("Jóvenes Mujeres", resultado.getNombre());
    }

    @Test
    void evaluarTarifa_edadCalculadaNoCoincideRango_retornaNull() {
        ParticipantsEntity participante = new ParticipantsEntity();
        // Alguien nacido hace 35 años (fuera del rango 18-29)
        String fechaNacimiento = java.time.LocalDate.now().minusYears(35).toString();
        participante.setRespuestasDinamicas(Map.of("fecha_nacimiento", fechaNacimiento));

        TarifaConfigEntity tarifaJovenes = new TarifaConfigEntity();
        tarifaJovenes.setNombre("Jóvenes");
        tarifaJovenes.setPrioridad(10);
        tarifaJovenes.setEsTarifaBase(false);

        CondicionTarifa reglaEdadMax = CondicionTarifa.builder()
                .campo("fecha_nacimiento")
                .operador(OperadorCondicionEnum.MENOR_O_IGUAL_QUE)
                .valor("29")
                .tipoRegla(com.zendov.modulos.pagos.enums.TipoReglaTarifaEnum.EDAD_CALCULADA)
                .build();

        tarifaJovenes.setReglasCondicionales(List.of(reglaEdadMax));

        TarifaConfigEntity resultado = evaluatorService.evaluarTarifa(participante, List.of(tarifaJovenes));
        assertNull(resultado);
    }

    @Test
    void evaluarTarifa_tarifasVaciasONull_retornaNull() {
        ParticipantsEntity participante = new ParticipantsEntity();
        assertNull(evaluatorService.evaluarTarifa(participante, null));
        assertNull(evaluatorService.evaluarTarifa(participante, List.of()));
        assertNull(evaluatorService.evaluarTarifa(null, List.of()));
    }
}
