package com.vignesh.eventticketingsystem.repository;

import com.vignesh.eventticketingsystem.entity.User;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    Optional<User> findByKeycloakId(String keycloakId);
}