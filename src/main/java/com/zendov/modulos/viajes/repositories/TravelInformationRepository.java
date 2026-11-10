package com.zendov.modulos.viajes.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.viajes.entities.TravelInformationEntity;

@Repository
public interface TravelInformationRepository extends JpaRepository<TravelInformationEntity, UUID> {

    Optional<TravelInformationEntity> findByParticipanteId(UUID id);

    @Query("SELECT t FROM TravelInformationEntity t JOIN FETCH t.participante")
    List<TravelInformationEntity> findAllWithParticipante();

}
