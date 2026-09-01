package com.goodNews.genesis.modulos.formularios.services;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.modulos.formularios.dtos.PlantillaCampoDTO;
import com.goodNews.genesis.modulos.formularios.entities.PlantillaCampoEntity;
import com.goodNews.genesis.modulos.formularios.repositories.PlantillaCampoRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PlantillaCampoService {

    private final PlantillaCampoRepository plantillaCampoRepository;

    @Transactional(readOnly = true)
    public List<PlantillaCampoDTO> obtenerTodas() {
        return plantillaCampoRepository.findAll().stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PlantillaCampoDTO> obtenerPorModulo(String modulo) {
        if (modulo == null || modulo.isBlank()) {
            return obtenerTodas();
        }
        String moduloNormalizado = modulo.trim().toUpperCase();
        return plantillaCampoRepository.findByModuloOrderByOrdenAsc(moduloNormalizado).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    private PlantillaCampoDTO mapToDTO(PlantillaCampoEntity entity) {
        return PlantillaCampoDTO.builder()
                .id(entity.getId())
                .llave(entity.getLlave())
                .etiqueta(entity.getEtiqueta())
                .tipo(entity.getTipo())
                .icono(entity.getIcono())
                .requerido(entity.getRequerido())
                .orden(entity.getOrden())
                .modulo(entity.getModulo())
                .opciones(entity.getOpciones())
                .reglasValidacion(entity.getReglasValidacion())
                .build();
    }
}
