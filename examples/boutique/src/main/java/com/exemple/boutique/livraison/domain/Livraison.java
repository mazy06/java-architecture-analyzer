package com.exemple.boutique.livraison.domain;

import jakarta.persistence.Entity;

@Entity
public class Livraison {
    private Long id;
    private String adresse;

    public Long getId() { return id; }
    public String getAdresse() { return adresse; }
}
