package com.exemple.boutique.client.domain;

import jakarta.persistence.Entity;

@Entity
public class Client {
    private Long id;
    private String email;

    public Long getId() { return id; }
    public String getEmail() { return email; }
}
