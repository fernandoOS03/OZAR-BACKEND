package com.zendov.modulos.pagos.repositories;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.pagos.entities.TransaccionEntity;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;

@Repository
public interface TransaccionRepository extends JpaRepository<TransaccionEntity, UUID> {
    @Query("SELECT t FROM TransaccionEntity t WHERE t.accountPay.id = :accountPayId ORDER BY t.fechaRegistro DESC")
    List<TransaccionEntity> findByAccountPayId(@Param("accountPayId") UUID accountPayId);

    @Query("SELECT t FROM TransaccionEntity t WHERE t.accountPay.id = :accountPayId AND t.estado = :estado ORDER BY t.fechaRegistro DESC")
    List<TransaccionEntity> findByAccountPayIdAndEstado(
            @Param("accountPayId") UUID accountPayId,
            @Param("estado") EstadoTransaccionEnum estado);

    @Query("SELECT COUNT(t) > 0 FROM TransaccionEntity t WHERE t.canalPago.id = :canalPagoId AND LOWER(t.numeroOperacion) = LOWER(:nroOperacion) AND t.estado = :estado")
    boolean existsByCanalPagoIdAndNroOperacionIgnoreCaseAndEstado(
            @Param("canalPagoId") UUID canalPagoId,
            @Param("nroOperacion") String nroOperacion,
            @Param("estado") EstadoTransaccionEnum estado);

    @Query("SELECT COUNT(t) FROM TransaccionEntity t WHERE t.accountPay.id = :accountPayId")
    long countByAccountPayId(@Param("accountPayId") UUID accountPayId);

    @Query(value = """
            SELECT t.id AS "transaccionId",
                   t.fecha_registro AS "fechaRegistro",
                   t.tipo AS "tipo",
                   t.estado AS "estado",
                   t.monto AS "monto",
                   COALESCE(t.codigo_moneda, 'PEN') AS "codigoMoneda",
                   t.canal_pago_id AS "canalPagoId",
                   c.nombre AS "nombreCanalPago",
                   t.metodo_pago AS "metodoPago",
                   t.numero_operacion AS "numeroOperacion",
                   t.notas AS "notas",
                   t.registrado_por AS "registradoPor",
                   p.id AS "participanteId",
                   concat_ws(' ', p.respuestas_dinamicas ->> 'nombres', p.respuestas_dinamicas ->> 'apellidos') AS "participanteNombreCompleto",
                   p.respuestas_dinamicas ->> 'nroDocumento' AS "participanteDocumento"
            FROM transacciones t
            LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id
            LEFT JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN canal_pago c ON c.id = t.canal_pago_id
            WHERE (CAST(:canalPagoId AS uuid) IS NULL OR t.canal_pago_id = CAST(:canalPagoId AS uuid))
              AND (
                CAST(:tipoCanal AS text) IS NULL
                OR (CAST(:tipoCanal AS text) = 'CAJAS' AND lower(coalesce(c.nombre, '')) LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'TRANSFERENCIA' AND c.tipo = 'TRANSFERENCIA_BANCARIA' AND lower(coalesce(c.nombre, '')) NOT LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'BILLETERA' AND c.tipo = 'BILLETERA_DIGITAL')
                OR (CAST(:tipoCanal AS text) = 'EFECTIVO' AND (c.tipo = 'EFECTIVO' OR t.metodo_pago = 'EFECTIVO'))
              )
              AND (CAST(:estado AS text) IS NULL OR t.estado = CAST(:estado AS text))
              AND (CAST(:fechaDesde AS timestamp) IS NULL OR t.fecha_registro >= CAST(:fechaDesde AS timestamp))
              AND (CAST(:fechaHasta AS timestamp) IS NULL OR t.fecha_registro <= CAST(:fechaHasta AS timestamp))
              AND (:search IS NULL OR
                   lower(coalesce(t.numero_operacion, '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            ORDER BY t.fecha_registro DESC
            """,
            countQuery = """
            SELECT count(t.id) FROM transacciones t
            LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id
            LEFT JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN canal_pago c ON c.id = t.canal_pago_id
            WHERE (CAST(:canalPagoId AS uuid) IS NULL OR t.canal_pago_id = CAST(:canalPagoId AS uuid))
              AND (
                CAST(:tipoCanal AS text) IS NULL
                OR (CAST(:tipoCanal AS text) = 'CAJAS' AND lower(coalesce(c.nombre, '')) LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'TRANSFERENCIA' AND c.tipo = 'TRANSFERENCIA_BANCARIA' AND lower(coalesce(c.nombre, '')) NOT LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'BILLETERA' AND c.tipo = 'BILLETERA_DIGITAL')
                OR (CAST(:tipoCanal AS text) = 'EFECTIVO' AND (c.tipo = 'EFECTIVO' OR t.metodo_pago = 'EFECTIVO'))
              )
              AND (CAST(:estado AS text) IS NULL OR t.estado = CAST(:estado AS text))
              AND (CAST(:fechaDesde AS timestamp) IS NULL OR t.fecha_registro >= CAST(:fechaDesde AS timestamp))
              AND (CAST(:fechaHasta AS timestamp) IS NULL OR t.fecha_registro <= CAST(:fechaHasta AS timestamp))
              AND (:search IS NULL OR
                   lower(coalesce(t.numero_operacion, '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            """,
            nativeQuery = true)
    Page<MovimientoArqueoProjection> buscarMovimientosProyeccion(
            @Param("canalPagoId") UUID canalPagoId,
            @Param("tipoCanal") String tipoCanal,
            @Param("estado") String estado,
            @Param("fechaDesde") LocalDateTime fechaDesde,
            @Param("fechaHasta") LocalDateTime fechaHasta,
            @Param("search") String search,
            Pageable pageable);

    @Query(value = """
            SELECT 
                COALESCE(t.codigo_moneda, 'PEN') AS "codigoMoneda",
                COALESCE(c.nombre, 'Sin canal') AS "nombreCanal",
                t.tipo AS "tipo",
                t.estado AS "estado",
                COUNT(t.id) AS "cantidad",
                SUM(COALESCE(t.monto, 0)) AS "totalMonto"
            FROM transacciones t
            LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id
            LEFT JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN canal_pago c ON c.id = t.canal_pago_id
            WHERE (CAST(:canalPagoId AS uuid) IS NULL OR t.canal_pago_id = CAST(:canalPagoId AS uuid))
              AND (
                CAST(:tipoCanal AS text) IS NULL
                OR (CAST(:tipoCanal AS text) = 'CAJAS' AND lower(coalesce(c.nombre, '')) LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'TRANSFERENCIA' AND c.tipo = 'TRANSFERENCIA_BANCARIA' AND lower(coalesce(c.nombre, '')) NOT LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'BILLETERA' AND c.tipo = 'BILLETERA_DIGITAL')
                OR (CAST(:tipoCanal AS text) = 'EFECTIVO' AND (c.tipo = 'EFECTIVO' OR t.metodo_pago = 'EFECTIVO'))
              )
              AND (CAST(:estado AS text) IS NULL OR t.estado = CAST(:estado AS text))
              AND (CAST(:fechaDesde AS timestamp) IS NULL OR t.fecha_registro >= CAST(:fechaDesde AS timestamp))
              AND (CAST(:fechaHasta AS timestamp) IS NULL OR t.fecha_registro <= CAST(:fechaHasta AS timestamp))
              AND (:search IS NULL OR
                   lower(coalesce(t.numero_operacion, '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            GROUP BY COALESCE(t.codigo_moneda, 'PEN'), COALESCE(c.nombre, 'Sin canal'), t.tipo, t.estado
            """, nativeQuery = true)
    List<ResumenArqueoAgregadoProjection> obtenerResumenAgregado(
            @Param("canalPagoId") UUID canalPagoId,
            @Param("tipoCanal") String tipoCanal,
            @Param("estado") String estado,
            @Param("fechaDesde") LocalDateTime fechaDesde,
            @Param("fechaHasta") LocalDateTime fechaHasta,
            @Param("search") String search);

    @Query(value = """
            SELECT t.* FROM transacciones t
            LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id
            LEFT JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN canal_pago c ON c.id = t.canal_pago_id
            WHERE (CAST(:canalPagoId AS uuid) IS NULL OR t.canal_pago_id = CAST(:canalPagoId AS uuid))
              AND (
                CAST(:tipoCanal AS text) IS NULL
                OR (CAST(:tipoCanal AS text) = 'CAJAS' AND lower(coalesce(c.nombre, '')) LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'TRANSFERENCIA' AND c.tipo = 'TRANSFERENCIA_BANCARIA' AND lower(coalesce(c.nombre, '')) NOT LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'BILLETERA' AND c.tipo = 'BILLETERA_DIGITAL')
                OR (CAST(:tipoCanal AS text) = 'EFECTIVO' AND (c.tipo = 'EFECTIVO' OR t.metodo_pago = 'EFECTIVO'))
              )
              AND (CAST(:estado AS text) IS NULL OR t.estado = CAST(:estado AS text))
              AND (CAST(:fechaDesde AS timestamp) IS NULL OR t.fecha_registro >= CAST(:fechaDesde AS timestamp))
              AND (CAST(:fechaHasta AS timestamp) IS NULL OR t.fecha_registro <= CAST(:fechaHasta AS timestamp))
              AND (:search IS NULL OR
                   lower(coalesce(t.numero_operacion, '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            ORDER BY t.fecha_registro DESC
<<<<<<< HEAD
            """,
            countQuery = """
            SELECT count(t.id) FROM transacciones t
            LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id
            LEFT JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN canal_pago c ON c.id = t.canal_pago_id
            WHERE (CAST(:canalPagoId AS uuid) IS NULL OR t.canal_pago_id = CAST(:canalPagoId AS uuid))
              AND (
                CAST(:tipoCanal AS text) IS NULL
                OR (CAST(:tipoCanal AS text) = 'CAJAS' AND lower(coalesce(c.nombre, '')) LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'TRANSFERENCIA' AND c.tipo = 'TRANSFERENCIA_BANCARIA' AND lower(coalesce(c.nombre, '')) NOT LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'BILLETERA' AND c.tipo = 'BILLETERA_DIGITAL')
                OR (CAST(:tipoCanal AS text) = 'EFECTIVO' AND (c.tipo = 'EFECTIVO' OR t.metodo_pago = 'EFECTIVO'))
              )
              AND (CAST(:estado AS text) IS NULL OR t.estado = CAST(:estado AS text))
              AND (CAST(:fechaDesde AS timestamp) IS NULL OR t.fecha_registro >= CAST(:fechaDesde AS timestamp))
              AND (CAST(:fechaHasta AS timestamp) IS NULL OR t.fecha_registro <= CAST(:fechaHasta AS timestamp))
              AND (:search IS NULL OR
                   lower(coalesce(t.numero_operacion, '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            """,
            nativeQuery = true)
    Page<TransaccionEntity> buscarMovimientos(
            @Param("canalPagoId") UUID canalPagoId,
            @Param("tipoCanal") String tipoCanal,
            @Param("estado") String estado,
            @Param("fechaDesde") LocalDateTime fechaDesde,
            @Param("fechaHasta") LocalDateTime fechaHasta,
            @Param("search") String search,
            Pageable pageable);

    @Query(value = """
            SELECT t.* FROM transacciones t
            LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id
            LEFT JOIN participantes p ON p.id = cp.participante_id
            LEFT JOIN canal_pago c ON c.id = t.canal_pago_id
            WHERE (CAST(:canalPagoId AS uuid) IS NULL OR t.canal_pago_id = CAST(:canalPagoId AS uuid))
              AND (
                CAST(:tipoCanal AS text) IS NULL
                OR (CAST(:tipoCanal AS text) = 'CAJAS' AND lower(coalesce(c.nombre, '')) LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'TRANSFERENCIA' AND c.tipo = 'TRANSFERENCIA_BANCARIA' AND lower(coalesce(c.nombre, '')) NOT LIKE 'caja%')
                OR (CAST(:tipoCanal AS text) = 'BILLETERA' AND c.tipo = 'BILLETERA_DIGITAL')
                OR (CAST(:tipoCanal AS text) = 'EFECTIVO' AND (c.tipo = 'EFECTIVO' OR t.metodo_pago = 'EFECTIVO'))
              )
              AND (CAST(:estado AS text) IS NULL OR t.estado = CAST(:estado AS text))
              AND (CAST(:fechaDesde AS timestamp) IS NULL OR t.fecha_registro >= CAST(:fechaDesde AS timestamp))
              AND (CAST(:fechaHasta AS timestamp) IS NULL OR t.fecha_registro <= CAST(:fechaHasta AS timestamp))
              AND (:search IS NULL OR
                   lower(coalesce(t.numero_operacion, '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            ORDER BY t.fecha_registro DESC
=======
>>>>>>> fec9d4446efa37512ac7ba54023c50449ee50249
            """, nativeQuery = true)
    List<TransaccionEntity> buscarTodosMovimientos(
            @Param("canalPagoId") UUID canalPagoId,
            @Param("tipoCanal") String tipoCanal,
            @Param("estado") String estado,
            @Param("fechaDesde") LocalDateTime fechaDesde,
            @Param("fechaHasta") LocalDateTime fechaHasta,
            @Param("search") String search);
}
