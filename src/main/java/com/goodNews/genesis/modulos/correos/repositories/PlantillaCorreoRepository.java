package com.goodNews.genesis.modulos.correos.repositories;

import com.goodNews.genesis.modulos.correos.entities.PlantillaCorreoEntity;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlantillaCorreoRepository extends JpaRepository<PlantillaCorreoEntity, UUID> {

    /**
     * Busca la plantilla asociada a un tipo de disparador.
     * Dado que el schema del tenant es fijo por request (via TenantContext),
     * esta consulta opera automáticamente sobre el schema correcto.
     */
    Optional<PlantillaCorreoEntity> findByTipoDisparador(TipoDisparadorEnum tipoDisparador);
}
