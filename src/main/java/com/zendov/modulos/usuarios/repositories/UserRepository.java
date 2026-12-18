package com.zendov.modulos.usuarios.repositories;

import com.zendov.modulos.usuarios.entities.UsersEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<UsersEntity, UUID> {
    Optional<UsersEntity> findByEmail(String email);

    @Query("SELECT u.tokenVersion FROM UsersEntity u WHERE u.userId = :userId AND u.estado = 1")
    Optional<Integer> findTokenVersionByUserId(@Param("userId") UUID userId);
}
