package com.goodNews.genesis.modulos.hoteles.repositories;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;

public interface HabitacionRepository extends JpaRepository<HabitacionEntity, UUID> {
    List<HabitacionEntity> findByHotelId(UUID hotelId);
}
