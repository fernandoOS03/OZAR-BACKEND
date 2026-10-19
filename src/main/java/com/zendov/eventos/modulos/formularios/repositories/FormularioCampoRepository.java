package com.zendov.eventos.modulos.formularios.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.zendov.eventos.modulos.formularios.entities.FormularioCampoEntity;

@Repository
public interface FormularioCampoRepository extends JpaRepository<FormularioCampoEntity, UUID> {

    List<FormularioCampoEntity> findAllByOrderByOrdenAsc();

    boolean existsByLlave(String llave);

    Optional<FormularioCampoEntity> findByLlave(String llave);

    FormularioCampoEntity findTopByOrderByOrdenDesc();
}