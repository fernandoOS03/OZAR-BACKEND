package com.zendov.eventos.modulos.scanner.repositories;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.zendov.eventos.modulos.scanner.entities.BeneficioEntity;

@Repository
public interface BeneficioRepository extends JpaRepository<BeneficioEntity, UUID> {

    List<BeneficioEntity> findAllByOrderByOrdenAsc();

    List<BeneficioEntity> findByEstadoTrueOrderByOrdenAsc();
}