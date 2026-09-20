package com.goodNews.genesis.modulos.scanner.repositories;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;

@Repository
public interface BeneficioRepository extends JpaRepository<BeneficioEntity, UUID> {

    @Query("SELECT b FROM BeneficioEntity b JOIN FETCH b.evento e WHERE e.id = :eventoId ORDER BY b.orden ASC")
    List<BeneficioEntity> findByEventoIdOrderByOrdenAsc(@Param("eventoId") UUID eventoId);

    @Query("SELECT b FROM BeneficioEntity b JOIN FETCH b.evento e WHERE e.id = :eventoId AND b.estado = true ORDER BY b.orden ASC")
    List<BeneficioEntity> findActivosByEventoIdOrderByOrdenAsc(@Param("eventoId") UUID eventoId);
}