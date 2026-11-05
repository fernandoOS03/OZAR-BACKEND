package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.entities.AccountPayEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.zendov.shared.enums.EstadoPagoEnum;
import java.util.Optional;
import java.util.UUID;

public interface AccountPayRepository extends JpaRepository<AccountPayEntity, UUID> {
    Optional<AccountPayEntity> findByParticipanteId(UUID participanteId);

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
                   (SELECT MAX(t.fecha_registro) FROM transacciones t
                    WHERE t.cuenta_pago_id = cp.id) AS "fechaUltimoMovimiento"
            FROM cuenta_pago cp
            JOIN participantes p ON p.id = cp.participante_id
            WHERE (:estadoPago IS NULL OR cp.estado_pago = :estadoPago)
              AND (:search IS NULL OR
                   lower(coalesce(p.respuestas_dinamicas ->> 'nroDocumento', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'nombres', '')) LIKE lower(concat('%', :search, '%'))
                   OR lower(coalesce(p.respuestas_dinamicas ->> 'apellidos', '')) LIKE lower(concat('%', :search, '%')))
            ORDER BY nombreCompleto, cp.id
            """, nativeQuery = true)
    Page<CuentaCobroProjection> buscarResumenes(
            @Param("estadoPago") EstadoPagoEnum estadoPago,
            @Param("search") String search,
            Pageable pageable);
}
