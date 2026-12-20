package com.exemple.boutique.produit.service;

import com.exemple.boutique.produit.domain.Produit;
import com.exemple.boutique.produit.repository.ProduitRepository;
import org.springframework.stereotype.Service;

@Service
public class ProduitService {
    private final ProduitRepository produitRepository;

    public ProduitService(ProduitRepository produitRepository) {
        this.produitRepository = produitRepository;
    }

    public Produit find(Long id) {
        return produitRepository.findById(id).orElseThrow(() -> new RuntimeException("Produit inconnu"));
    }
}
