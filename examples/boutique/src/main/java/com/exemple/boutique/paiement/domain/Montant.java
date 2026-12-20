package com.exemple.boutique.paiement.domain;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

@Embeddable
public class Montant {
    private BigDecimal valeur;

    public BigDecimal getValeur() { return valeur; }
    public void setValeur(BigDecimal valeur) { this.valeur = valeur; }
}
