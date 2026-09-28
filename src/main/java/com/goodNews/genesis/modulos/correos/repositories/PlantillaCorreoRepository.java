package com.goodNews.genesis.modulos.correos.repositories;

import com.goodNews.genesis.modulos.correos.entities.PlantillaCorreoEntity;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlantillaCorreoRepository extends JpaRepository<PlantillaCorreoEntity, UUID> {

    Optional<PlantillaCorreoEntity> findByTipoDisparador(TipoDisparadorEnum tipoDisparador);
}