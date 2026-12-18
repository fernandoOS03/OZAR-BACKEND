package com.zendov.modulos.hoteles.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.zendov.modulos.hoteles.entities.HabitacionEntity;

import jakarta.persistence.LockModeType;

public interface HabitacionRepository extends JpaRepository<HabitacionEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HabitacionEntity h WHERE h.id = :id")
    Optional<HabitacionEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HabitacionEntity h ORDER BY h.id ASC")
    List<HabitacionEntity> findAllForUpdate();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HabitacionEntity h WHERE h.hotel.id = :hotelId ORDER BY h.id ASC")
    List<HabitacionEntity> findByHotelIdForUpdate(@Param("hotelId") UUID hotelId);

    @Query("SELECT COUNT(p) FROM ParticipantsEntity p WHERE p.habitacion.hotel.id = :hotelId AND p.deletedAt IS NULL")
    long countParticipantesAsignadosByHotelId(@Param("hotelId") UUID hotelId);

    boolean existsByHotelIdAndNumeroIgnoreCase(UUID hotelId, String numero);

    boolean existsByHotelIdAndNumeroIgnoreCaseAndIdNot(UUID hotelId, String numero, UUID id);
}
