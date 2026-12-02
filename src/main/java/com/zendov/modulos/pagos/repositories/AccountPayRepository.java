package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.entities.AccountPayEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountPayRepository extends JpaRepository<AccountPayEntity, UUID> {
    Optional<AccountPayEntity> findByParticipanteId(UUID participanteId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cp FROM AccountPayEntity cp WHERE cp.id = :id")
    Optional<AccountPayEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cp FROM AccountPayEntity cp WHERE cp.participante.id = :participanteId")
    Optional<AccountPayEntity> findByParticipanteIdForUpdate(@Param("participanteId") UUID participanteId);

    @Query("""
            SELECT cp FROM AccountPayEntity cp
            WHERE cp.participante.id IN :participanteIds
            """)
    List<AccountPayEntity> findByParticipanteIdIn(@Param("participanteIds") Collection<UUID> participanteIds);

    @Query("""
            SELECT cp FROM AccountPayEntity cp
            WHERE cp.participante.id IN :participanteIds
              AND (cp.totalAbonado IS NULL OR cp.totalAbonado = 0)
            """)
    List<AccountPayEntity> findByParticipanteIdInAndTotalAbonadoZero(@Param("participanteIds") Collection<UUID> participanteIds);

    @Query(value = """
            SELECT cp.id AS "cuentaPagoId",
                   p.id AS "participanteId",
                   p.respuestas_dinamicas ->> 'nroDocumento' AS "documento",
                   concat_ws(' ', p.respuestas_dinamicas ->> 'nombres',
                                  p.respuestas_dinamicas ->> 'apellidos') AS "nombreCompleto",
                   p.categoria_tarifa AS "categoriaTarifa",
                   cp.codigo_moneda AS "codigoMoneda",
                   COALESCE(cp.tarifa_congelada, cp.tarifa_estimada) AS "montoObjetivo",
                   COALESCE(cp.total_abonado, 0) AS "totalAbonado",
                   GREATEST(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0)
                            - COALESCE(cp.total_abonado, 0), 0) AS "saldoPendiente",
                   cp.estado_pago AS "estadoPago",
                   ult_t.max_fecha AS "fechaUltimoMovimiento"
            FROM cuenta_pago cp
            JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN (
                SELECT cuenta_pago_id, MAX(fecha_registro) AS max_fecha
                FROM transacciones
                WHERE estado = 'ACTIVA'
                GROUP BY cuenta_pago_id
            ) ult_t ON ult_t.cuenta_pago_id = cp.id
            WHERE p.deleted_at IS NULL
              AND (
                (:sinTarifa IS TRUE AND (p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL)))
                OR ((:sinTarifa IS NULL OR :sinTarifa IS FALSE) AND (
                    CAST(:estadoPago AS text) IS NULL
                    OR (cp.estado_pago = CAST(:estadoPago AS text) AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL)))
                ))
              )
              AND (:search IS NULL OR
                   lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            ORDER BY "nombreCompleto", cp.id
            """,
            countQuery = """
            SELECT count(*)
            FROM cuenta_pago cp
            JOIN participantes p ON p.id = cp.participante_id
            WHERE p.deleted_at IS NULL
              AND (
                (:sinTarifa IS TRUE AND (p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL)))
                OR ((:sinTarifa IS NULL OR :sinTarifa IS FALSE) AND (
                    CAST(:estadoPago AS text) IS NULL
                    OR (cp.estado_pago = CAST(:estadoPago AS text) AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL)))
                ))
              )
              AND (:search IS NULL OR
                   lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            """,
            nativeQuery = true)
    Page<CuentaCobroProjection> buscarResumenes(
            @Param("estadoPago") String estadoPago,
            @Param("sinTarifa") Boolean sinTarifa,
            @Param("search") String search,
            Pageable pageable);

    @Query(value = """
            SELECT cp.id AS "cuentaPagoId",
                   p.id AS "participanteId",
                   p.respuestas_dinamicas ->> 'nroDocumento' AS "documento",
                   concat_ws(' ', p.respuestas_dinamicas ->> 'nombres',
                                  p.respuestas_dinamicas ->> 'apellidos') AS "nombreCompleto",
                   p.categoria_tarifa AS "categoriaTarifa",
                   cp.codigo_moneda AS "codigoMoneda",
                   COALESCE(cp.tarifa_congelada, cp.tarifa_estimada) AS "montoObjetivo",
                   COALESCE(cp.total_abonado, 0) AS "totalAbonado",
                   GREATEST(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0)
                            - COALESCE(cp.total_abonado, 0), 0) AS "saldoPendiente",
                   cp.estado_pago AS "estadoPago",
                   ult_t.max_fecha AS "fechaUltimoMovimiento"
            FROM cuenta_pago cp
            JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN (
                SELECT cuenta_pago_id, MAX(fecha_registro) AS max_fecha
                FROM transacciones
                WHERE estado = 'ACTIVA'
                GROUP BY cuenta_pago_id
            ) ult_t ON ult_t.cuenta_pago_id = cp.id
            WHERE p.deleted_at IS NULL
              AND (
                (:sinTarifa IS TRUE AND (p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL)))
                OR ((:sinTarifa IS NULL OR :sinTarifa IS FALSE) AND (
                    CAST(:estadoPago AS text) IS NULL
                    OR (cp.estado_pago = CAST(:estadoPago AS text) AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL)))
                ))
              )
              AND (:search IS NULL OR
                   lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            ORDER BY "nombreCompleto", cp.id
            """, nativeQuery = true)
    List<CuentaCobroProjection> buscarTodosResumenes(
            @Param("estadoPago") String estadoPago,
            @Param("sinTarifa") Boolean sinTarifa,
            @Param("search") String search);

    @Query(value = """
            SELECT COALESCE(cp.codigo_moneda, 'USD') AS "codigoMoneda",
                   COALESCE(SUM(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0)), 0) AS "totalAsignado",
                   COALESCE(SUM(COALESCE(cp.total_abonado, 0)), 0) AS "totalAbonado",
                   COALESCE(SUM(GREATEST(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0)
                                         - COALESCE(cp.total_abonado, 0), 0)), 0) AS "saldoPendiente",
                   COUNT(*) AS "totalCuentas",
                   COUNT(CASE WHEN p.categoria_tarifa IS NULL OR (cp.tarifa_congelada IS NULL AND cp.tarifa_estimada IS NULL) THEN 1 END) AS "sinTarifa",
                   COUNT(CASE WHEN cp.estado_pago = 'PENDIENTE' AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_congelada IS NULL AND cp.tarifa_estimada IS NULL)) THEN 1 END) AS "pendiente",
                   COUNT(CASE WHEN cp.estado_pago = 'PARCIAL' AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_congelada IS NULL AND cp.tarifa_estimada IS NULL)) THEN 1 END) AS "parcial",
                   COUNT(CASE WHEN cp.estado_pago = 'COMPLETADO' AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_congelada IS NULL AND cp.tarifa_estimada IS NULL)) THEN 1 END) AS "completado",
                   COUNT(CASE WHEN cp.estado_pago = 'EXONERADO' AND NOT (p.categoria_tarifa IS NULL OR (cp.tarifa_congelada IS NULL AND cp.tarifa_estimada IS NULL)) THEN 1 END) AS "exonerado"
            FROM cuenta_pago cp
            LEFT JOIN participantes p ON p.id = cp.participante_id
            WHERE p.deleted_at IS NULL
            GROUP BY COALESCE(cp.codigo_moneda, 'USD')
            ORDER BY 1
            """, nativeQuery = true)
    List<KpiCuentaCobroProjection> obtenerKpisGlobales();
}
