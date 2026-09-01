package com.goodNews.genesis.modulos.participantes.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface ParticipantRepository extends JpaRepository<ParticipantsEntity, UUID> {
    
    @Query(value = "SELECT EXISTS(SELECT 1 FROM participantes WHERE respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento)", nativeQuery = true)
    boolean existsByNroDocumento(@Param("nroDocumento") String nroDocumento);

    Optional<ParticipantsEntity> findById(UUID id);

    @Query(value = "SELECT * FROM participantes WHERE respuestas_dinamicas ->> 'nombres' = :nombres LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNombres(@Param("nombres") String nombres);

    @Query(value = "SELECT * FROM participantes WHERE respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento AND codigo_viaje = :codigoViaje LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNroDocumentoAndCodigoViaje(@Param("nroDocumento") String nroDocumento, @Param("codigoViaje") String codigoViaje);

    @Query(value = "SELECT * FROM participantes WHERE respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento OR respuestas_dinamicas ->> 'numeroDocumento' = :nroDocumento OR respuestas_dinamicas ->> 'documentoIdentidad' = :nroDocumento LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNroDocumentoAny(@Param("nroDocumento") String nroDocumento);

    @Query(value = "SELECT * FROM participantes WHERE codigo_viaje = :codigoViaje LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByCodigoViaje(@Param("codigoViaje") String codigoViaje);

    @Query(value = "SELECT * FROM participantes WHERE LOWER(respuestas_dinamicas ->> 'pais') = LOWER(:pais)", nativeQuery = true)
    List<ParticipantsEntity> findByPaisIgnoreCase(@Param("pais") String pais);

    List<ParticipantsEntity> findByEstadoGeneral(EstadoGeneralEnum estadoGeneral);

    List<ParticipantsEntity> findByGrupoIsNull();

    List<ParticipantsEntity> findByHabitacionIsNull();

    List<ParticipantsEntity> findByGrupoId(UUID grupoId);

    long countByHabitacionId(UUID habitacionId);
}




