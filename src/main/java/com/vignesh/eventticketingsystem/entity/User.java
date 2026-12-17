package com.vignesh.eventticketingsystem.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Column;

import lombok.Getter;
import lombok.Setter;

import jakarta.persistence.Table;

@Entity
@Table(name = "users")
@Getter
@Setter
public class User {

    @Id
    @GeneratedValue
    private Long Id;

    private String name;

    @Column(unique = true)
    private String email;

    private String password;

    private String role;

    @Column(unique = true, nullable = false)
    private String keycloakId;
}
