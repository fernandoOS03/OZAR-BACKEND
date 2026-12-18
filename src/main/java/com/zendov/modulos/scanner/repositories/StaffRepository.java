package com.zendov.modulos.scanner.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.scanner.entities.StaffEntity;

@Repository
public interface StaffRepository extends JpaRepository<StaffEntity, UUID> {

    @Query("SELECT s FROM StaffEntity s JOIN FETCH s.evento e " +
            "WHERE s.documentoIdentidad = :documento AND s.estadoActivo = true AND e.activo = true")
    List<StaffEntity> findActivosByDocumentoIdentidad(@Param("documento") String documento);

    @Query("SELECT s FROM StaffEntity s JOIN FETCH s.evento e " +
            "WHERE s.documentoIdentidad = :documento AND s.estadoActivo = true")
    Optional<StaffEntity> findByDocumentoIdentidadAndActivo(@Param("documento") String documento);

    @Query("SELECT s FROM StaffEntity s JOIN FETCH s.evento e WHERE e.id = :eventoId ORDER BY s.nombreCompleto ASC")
    List<StaffEntity> findByEventoId(@Param("eventoId") UUID eventoId);

    boolean existsByDocumentoIdentidadAndEventoId(String documentoIdentidad, UUID eventoId);

    @Query("SELECT s.tokenVersion FROM StaffEntity s WHERE s.id = :staffId AND s.estadoActivo = true AND s.evento.activo = true AND s.evento.estadoEvento <> com.zendov.modulos.eventos.enums.EstadoEvento.FINALIZADO")
    Optional<Integer> findActiveTokenVersionById(@Param("staffId") UUID staffId);

    @Query("SELECT s.id FROM StaffEntity s WHERE s.evento.id = :eventoId")
    List<UUID> findIdsByEventoId(@Param("eventoId") UUID eventoId);

    @Modifying
    @Query("UPDATE StaffEntity s SET s.tokenVersion = s.tokenVersion + 1 WHERE s.evento.id = :eventoId")
    int incrementTokenVersionByEventoId(@Param("eventoId") UUID eventoId);
}