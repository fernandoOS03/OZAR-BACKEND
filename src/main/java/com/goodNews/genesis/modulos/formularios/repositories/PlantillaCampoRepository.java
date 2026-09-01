package com.goodNews.genesis.modulos.formularios.repositories;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.goodNews.genesis.modulos.formularios.entities.PlantillaCampoEntity;

@Repository
public interface PlantillaCampoRepository extends JpaRepository<PlantillaCampoEntity, UUID> {

    List<PlantillaCampoEntity> findByModuloOrderByOrdenAsc(String modulo);
}
