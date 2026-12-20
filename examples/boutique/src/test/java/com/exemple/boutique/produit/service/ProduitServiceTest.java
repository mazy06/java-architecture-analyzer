package com.exemple.boutique.produit.service;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.exemple.boutique.produit.repository.ProduitRepository;
import org.junit.jupiter.api.Test;

class ProduitServiceTest {
    @Test void refusesAnUnknownProduct() {
        assertThrows(RuntimeException.class, () -> new ProduitService(new ProduitRepository()).find(1L));
    }
}
