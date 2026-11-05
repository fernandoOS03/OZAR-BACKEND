package com.zendov.modulos.pagos.services;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.zendov.core.exceptions.BadRequestException;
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
    void evaluarTarifa_noCoincideRegla_retornaTarifaBase() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of("pais", "Chile"));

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
        assertEquals("Tarifa Base", resultado.getNombre());
    }

    @Test
    void evaluarTarifa_comparacionNumericaInvalida_lanzaBadRequestException() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of("edad", "no-es-numero"));

        TarifaConfigEntity tarifa = new TarifaConfigEntity();
        tarifa.setNombre("Tarifa Adultos");
        tarifa.setPrioridad(5);
        tarifa.setEsTarifaBase(false);
        tarifa.setReglasCondicionales(List.of(
                new CondicionTarifa("edad", OperadorCondicionEnum.MAYOR_QUE, "18")));

        List<TarifaConfigEntity> tarifas = new ArrayList<>(List.of(tarifa));

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> evaluatorService.evaluarTarifa(participante, tarifas));

        assertTrue(ex.getMessage().contains("no son numéricos"));
    }
}
