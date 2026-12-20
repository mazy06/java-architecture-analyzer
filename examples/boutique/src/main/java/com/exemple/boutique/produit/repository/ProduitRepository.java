package com.exemple.boutique.produit.repository;

import com.exemple.boutique.produit.domain.Produit;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class ProduitRepository {
    public Optional<Produit> findById(Long id) { return Optional.empty(); }
    public List<Produit> findAll() { return List.of(); }
    public Produit save(Produit value) { return value; }
}
