package com.exemple.boutique.paiement.domain;

import jakarta.persistence.Entity;

@Entity
public class Paiement {
    private Long id;
    private String reference;

    public Long getId() { return id; }
    public String getReference() { return reference; }
}
