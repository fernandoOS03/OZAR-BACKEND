package com.goodNews.genesis.modulos.scanner.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.goodNews.genesis.modulos.scanner.entities.EscaneoEntity;

@Repository
public interface EscaneoRepository extends JpaRepository<EscaneoEntity, UUID> {

    /**
     * Consulta optimizada con JOIN FETCH explícito sobre las relaciones
     * para recuperar los escaneos de un evento sin dejar entidades nulas ni lazies sin resolver.
     */
    @Query("SELECT e FROM EscaneoEntity e " +
           "JOIN FETCH e.participante p " +
           "JOIN FETCH e.beneficio b " +
           "LEFT JOIN FETCH e.staff s " +
           "WHERE b.evento.id = :eventoId")
    List<EscaneoEntity> findByEventoIdWithFetch(@Param("eventoId") UUID eventoId);

    Optional<EscaneoEntity> findByParticipanteIdAndBeneficioId(UUID participanteId, UUID beneficioId);
}
