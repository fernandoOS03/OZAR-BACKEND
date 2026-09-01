package com.goodNews.genesis.modulos.scanner.repositories;

import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface StaffRepository extends JpaRepository<StaffEntity, UUID> {

    /**
     * Busca un staff por su documento de identidad y que esté activo.
     * El JOIN FETCH garantiza que los datos del evento se carguen
     * en la misma consulta, evitando que el DTO retorne null en esos campos.
     */
    @Query("SELECT s FROM StaffEntity s JOIN FETCH s.evento e " +
           "WHERE s.documentoIdentidad = :documento AND s.estadoActivo = true")
    Optional<StaffEntity> findByDocumentoIdentidadAndActivo(@Param("documento") String documento);

    /**
     * Obtiene el listado de miembros de staff asignados a un evento.
     */
    @Query("SELECT s FROM StaffEntity s JOIN FETCH s.evento e WHERE e.id = :eventoId ORDER BY s.nombreCompleto ASC")
    List<StaffEntity> findByEventoId(@Param("eventoId") UUID eventoId);

    /**
     * Verifica si ya existe un staff con ese documento en un evento específico.
     */
    boolean existsByDocumentoIdentidadAndEventoId(String documentoIdentidad, UUID eventoId);
}
