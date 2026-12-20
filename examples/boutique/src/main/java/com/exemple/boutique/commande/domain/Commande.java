package com.exemple.boutique.commande.domain;

import jakarta.persistence.Entity;

@Entity
public class Commande {
    private Long id;
    private String numero;

    public Long getId() { return id; }
    public String getNumero() { return numero; }
}
