package com.zendov.modulos.hoteles.repositories;

import java.util.UUID;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import com.zendov.modulos.hoteles.entities.HotelEntity;

public interface HotelRepository extends JpaRepository<HotelEntity, UUID> {

    @Query("""
            SELECT h.id AS hotelId, h.nombre AS nombre, h.direccion AS direccion,
                   hab.id AS habitacionId, hab.numero AS numero,
                   hab.capacidadMax AS capacidadMax, hab.genero AS genero,
                   hab.edadMinima AS edadMinima, hab.edadMaxima AS edadMaxima,
                   hab.criteriosDinamicos AS criteriosDinamicos,
                   COUNT(p.id) AS ocupacionActual
            FROM HotelEntity h
            LEFT JOIN h.habitaciones hab
            LEFT JOIN hab.participantes p
            GROUP BY h.id, h.nombre, h.direccion, hab.id, hab.numero,
                     hab.capacidadMax, hab.genero, hab.edadMinima,
                     hab.edadMaxima, hab.criteriosDinamicos,
                     h.createdAt, hab.createdAt
            ORDER BY h.createdAt, hab.createdAt
            """)
    List<HotelListadoProjection> findAllForListing();
}
