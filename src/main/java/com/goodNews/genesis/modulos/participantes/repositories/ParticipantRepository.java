package com.goodNews.genesis.modulos.participantes.repositories;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ParticipantRepository extends JpaRepository<ParticipantsEntity, UUID> {

    // ── OPTIMIZADO: Un solo JOIN FETCH elimina el N+1 en travelInformation,
    //    accountPay, grupo (con maestro) y habitacion (con hotel). ──
    @Query("""
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            LEFT JOIN FETCH p.grupo g
            LEFT JOIN FETCH g.maestro
            LEFT JOIN FETCH p.habitacion h
            LEFT JOIN FETCH h.hotel
            """)
    List<ParticipantsEntity> findAllWithRelations();

    // ── Para sin-grupo: trae solo las relaciones necesarias (pago + grupo es null) ──
    @Query("""
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            LEFT JOIN FETCH p.habitacion h
            LEFT JOIN FETCH h.hotel
            WHERE p.grupo IS NULL
            """)
    List<ParticipantsEntity> findByGrupoIsNullWithRelations();

    // ── Para sin-habitación: trae relaciones necesarias (pago + habitacion es null) ──
    @Query("""
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            LEFT JOIN FETCH p.grupo g
            LEFT JOIN FETCH g.maestro
            WHERE p.habitacion IS NULL
            """)
    List<ParticipantsEntity> findByHabitacionIsNullWithRelations();

    @Query(value = "SELECT EXISTS(SELECT 1 FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento)", nativeQuery = true)
    boolean existsByNroDocumento(@Param("nroDocumento") String nroDocumento);

    Optional<ParticipantsEntity> findById(UUID id);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nombres' = :nombres LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNombres(@Param("nombres") String nombres);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento AND codigo_viaje = :codigoViaje LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNroDocumentoAndCodigoViaje(@Param("nroDocumento") String nroDocumento, @Param("codigoViaje") String codigoViaje);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNroDocumento(@Param("nroDocumento") String nroDocumento);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND codigo_viaje = :codigoViaje LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByCodigoViaje(@Param("codigoViaje") String codigoViaje);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND LOWER(respuestas_dinamicas ->> 'pais') = LOWER(:pais)", nativeQuery = true)
    List<ParticipantsEntity> findByPaisIgnoreCase(@Param("pais") String pais);

    List<ParticipantsEntity> findByEstadoGeneral(EstadoGeneralEnum estadoGeneral);

    @EntityGraph(attributePaths = "grupo")
    List<ParticipantsEntity> findByEstadoGeneralOrderByCreatedAtAsc(EstadoGeneralEnum estadoGeneral);

    List<ParticipantsEntity> findByGrupoIsNull();

    List<ParticipantsEntity> findByHabitacionIsNull();

    List<ParticipantsEntity> findByGrupoId(UUID grupoId);

    long countByHabitacionId(UUID habitacionId);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM grupos WHERE maestro_id = :participanteId)", nativeQuery = true)
    boolean existsAsGroupMaster(@Param("participanteId") UUID participanteId);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM cuenta_pago cp
                JOIN transacciones t ON t.cuenta_pago_id = cp.id
                WHERE cp.participante_id = :participanteId
            )
            """, nativeQuery = true)
    boolean existsWithPaidTransactions(@Param("participanteId") UUID participanteId);

    @Query("SELECT p.habitacion.id, COUNT(p) FROM ParticipantsEntity p WHERE p.habitacion IS NOT NULL GROUP BY p.habitacion.id")
    List<Object[]> countParticipantesPorHabitacion();
}
