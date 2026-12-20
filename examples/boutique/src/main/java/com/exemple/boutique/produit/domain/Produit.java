package com.exemple.boutique.produit.domain;

import jakarta.persistence.Entity;

@Entity
public class Produit {
    private Long id;
    private String nom;

    public Long getId() { return id; }
    public String getNom() { return nom; }
}
