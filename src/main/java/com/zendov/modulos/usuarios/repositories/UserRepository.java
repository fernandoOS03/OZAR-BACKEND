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

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndUserIdNot(String email, UUID userId);

    @Query("SELECT u.tokenVersion FROM UsersEntity u WHERE u.userId = :userId")
    Optional<Integer> findTokenVersionByUserId(@Param("userId") UUID userId);
}
