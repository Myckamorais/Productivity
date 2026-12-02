package com.myck.productivity.user.repository;

import com.myck.productivity.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    // Só a data da última troca de senha (sem carregar o usuário inteiro): consultada pelo filtro JWT em toda
    // requisição autenticada, para recusar tokens emitidos antes da troca
    @Query("select u.passwordChangedAt from User u where u.id = :id")
    Optional<Instant> findPasswordChangedAtById(@Param("id") Long id);
}
