package com.zendov.eventos.modulos.hoteles.repositories;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import com.zendov.eventos.modulos.hoteles.entities.HabitacionEntity;

public interface HabitacionRepository extends JpaRepository<HabitacionEntity, UUID> {
    List<HabitacionEntity> findByHotelId(UUID hotelId);
}
