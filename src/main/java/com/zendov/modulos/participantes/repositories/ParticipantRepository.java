package com.zendov.modulos.participantes.repositories;

import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.EstadoGeneralEnum;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ParticipantRepository extends JpaRepository<ParticipantsEntity, UUID> {

    // ── OPTIMIZADO: Un solo JOIN FETCH elimina el N+1 en travelInformation,
    // accountPay, grupo (con maestro) y habitacion (con hotel). ──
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

    @Query(value = """
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            LEFT JOIN FETCH p.grupo g
            LEFT JOIN FETCH g.maestro
            LEFT JOIN FETCH p.habitacion h
            LEFT JOIN FETCH h.hotel
            """,
            countQuery = "SELECT count(p) FROM ParticipantsEntity p")
    Page<ParticipantsEntity> findAllWithRelations(Pageable pageable);

    @Query(value = """
            SELECT p.*
            FROM participantes p
            WHERE p.deleted_at IS NULL
              AND p.estado_general IN ('CONFIRMADO', 'COMPLETADO')
              AND (
                    :search IS NULL
                    OR TRIM(:search) = ''
                    OR COALESCE(
                        p.respuestas_dinamicas->>'nombres',
                        p.respuestas_dinamicas->>'nombre_s',
                        p.respuestas_dinamicas->>'nombre',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(
                        p.respuestas_dinamicas->>'apellidos',
                        p.respuestas_dinamicas->>'apellido',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(
                        p.respuestas_dinamicas->>'email',
                        p.respuestas_dinamicas->>'correo',
                        p.respuestas_dinamicas->>'correo_electronico',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(
                        p.respuestas_dinamicas->>'nroDocumento',
                        p.respuestas_dinamicas->>'dni',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(p.codigo_viaje, '') ILIKE CONCAT('%', :search, '%')
                  )
            ORDER BY p.created_at ASC
            """,
            countQuery = """
            SELECT COUNT(*)
            FROM participantes p
            WHERE p.deleted_at IS NULL
              AND p.estado_general IN ('CONFIRMADO', 'COMPLETADO')
              AND (
                    :search IS NULL
                    OR TRIM(:search) = ''
                    OR COALESCE(
                        p.respuestas_dinamicas->>'nombres',
                        p.respuestas_dinamicas->>'nombre_s',
                        p.respuestas_dinamicas->>'nombre',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(
                        p.respuestas_dinamicas->>'apellidos',
                        p.respuestas_dinamicas->>'apellido',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(
                        p.respuestas_dinamicas->>'email',
                        p.respuestas_dinamicas->>'correo',
                        p.respuestas_dinamicas->>'correo_electronico',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(
                        p.respuestas_dinamicas->>'nroDocumento',
                        p.respuestas_dinamicas->>'dni',
                        '') ILIKE CONCAT('%', :search, '%')
                    OR COALESCE(p.codigo_viaje, '') ILIKE CONCAT('%', :search, '%')
                  )
            """,
            nativeQuery = true)
    Page<ParticipantsEntity> findConfirmadosParaScannerPaginado(
            @Param("search") String search,
            Pageable pageable);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' IN (:dnis)", nativeQuery = true)
    List<ParticipantsEntity> findByNroDocumentoIn(@Param("dnis") Collection<String> dnis);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND codigo_viaje IN (:codigos)", nativeQuery = true)
    List<ParticipantsEntity> findByCodigoViajeIn(@Param("codigos") Collection<String> codigos);

    @Query("""
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            LEFT JOIN FETCH p.habitacion h
            LEFT JOIN FETCH h.hotel
            WHERE p.grupo IS NULL AND p.estadoGeneral IN (:estados)
            """)
    List<ParticipantsEntity> findByGrupoIsNullAndEstadoGeneralInWithRelations(@Param("estados") Collection<EstadoGeneralEnum> estados);

    @Query("""
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            LEFT JOIN FETCH p.grupo g
            LEFT JOIN FETCH g.maestro
            WHERE p.habitacion IS NULL AND p.estadoGeneral IN (:estados)
            """)
    List<ParticipantsEntity> findByHabitacionIsNullAndEstadoGeneralInWithRelations(@Param("estados") Collection<EstadoGeneralEnum> estados);

    @Query(value = """
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN FETCH p.travelInformation
            """,
            countQuery = "SELECT count(p) FROM ParticipantsEntity p")
    Page<ParticipantsEntity> findAllWithTravelInformation(Pageable pageable);

    @Query(value = "SELECT EXISTS(SELECT 1 FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento)", nativeQuery = true)
    boolean existsByNroDocumento(@Param("nroDocumento") String nroDocumento);

    // "habitacion.hotel": NotificacionDispatcherService.construirVariables lee el hotel con la entidad
    // ya desasociada de la sesion (open-in-view=false); sin esta ruta lanza LazyInitializationException (P-01).
    @EntityGraph(attributePaths = {"travelInformation", "accountPay", "grupo", "habitacion", "habitacion.hotel"})
    Optional<ParticipantsEntity> findById(UUID id);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento AND codigo_viaje = :codigoViaje LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNroDocumentoAndCodigoViaje(@Param("nroDocumento") String nroDocumento,
            @Param("codigoViaje") String codigoViaje);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND respuestas_dinamicas ->> 'nroDocumento' = :nroDocumento LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByNroDocumento(@Param("nroDocumento") String nroDocumento);

    @Query(value = "SELECT * FROM participantes WHERE deleted_at IS NULL AND codigo_viaje = :codigoViaje LIMIT 1", nativeQuery = true)
    Optional<ParticipantsEntity> findByCodigoViaje(@Param("codigoViaje") String codigoViaje);

    List<ParticipantsEntity> findByGrupoIsNullAndEstadoGeneralIn(Collection<EstadoGeneralEnum> estados);

    List<ParticipantsEntity> findByHabitacionIsNullAndEstadoGeneralIn(Collection<EstadoGeneralEnum> estados);

    @EntityGraph(attributePaths = {"travelInformation", "accountPay"})
    List<ParticipantsEntity> findByGrupoId(UUID grupoId);

    long countByGrupoId(UUID grupoId);

    long countByGrupoIdAndIdNot(UUID grupoId, UUID id);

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

    interface HabitacionOcupacionProjection {
        UUID getHabitacionId();
        Long getOcupacionActual();
    }

    @Query("SELECT p.habitacion.id AS habitacionId, COUNT(p) AS ocupacionActual FROM ParticipantsEntity p WHERE p.habitacion IS NOT NULL GROUP BY p.habitacion.id")
    List<HabitacionOcupacionProjection> countParticipantesPorHabitacion();

    @Query("SELECT p.habitacion.id AS habitacionId, COUNT(p) AS ocupacionActual FROM ParticipantsEntity p WHERE p.habitacion IS NOT NULL AND p.habitacion.hotel.id = :hotelId GROUP BY p.habitacion.id")
    List<HabitacionOcupacionProjection> countParticipantesPorHabitacionByHotelId(@Param("hotelId") UUID hotelId);

    @Query("""
            SELECT p FROM ParticipantsEntity p
            LEFT JOIN AccountPayEntity a ON a.participante.id = p.id
            WHERE p.deletedAt IS NULL
              AND (a.id IS NULL OR a.totalAbonado IS NULL OR a.totalAbonado = 0)
              AND (:lastId IS NULL OR p.id > :lastId)
            ORDER BY p.id ASC
            """)
    List<ParticipantsEntity> findActivePendingSyncKeyset(
            @Param("lastId") UUID lastId,
            Pageable pageable);

    @Query("""
            SELECT p FROM ParticipantsEntity p
            WHERE LOWER(p.categoriaTarifa) = LOWER(:categoriaTarifa)
              AND p.deletedAt IS NULL
              AND (:lastId IS NULL OR p.id > :lastId)
            ORDER BY p.id ASC
            """)
    List<ParticipantsEntity> findByCategoriaTarifaKeyset(
            @Param("categoriaTarifa") String categoriaTarifa,
            @Param("lastId") UUID lastId,
            Pageable pageable);

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
            UPDATE participantes
            SET codigo_viaje = :codigo
            WHERE id = :id
              AND (codigo_viaje IS NULL OR TRIM(codigo_viaje) = '')
            """, nativeQuery = true)
    int asignarCodigoSiNoExiste(
            @Param("id") UUID id,
            @Param("codigo") String codigo
    );
}
