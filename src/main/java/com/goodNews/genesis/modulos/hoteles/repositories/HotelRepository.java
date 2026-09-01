package com.goodNews.genesis.modulos.hoteles.repositories;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import com.goodNews.genesis.modulos.hoteles.entities.HotelEntity;

public interface HotelRepository extends JpaRepository<HotelEntity, UUID> {
}
