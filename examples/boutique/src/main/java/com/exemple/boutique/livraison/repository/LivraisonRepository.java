package com.exemple.boutique.livraison.repository;

import com.exemple.boutique.livraison.domain.Livraison;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class LivraisonRepository {
    public Optional<Livraison> findById(Long id) { return Optional.empty(); }
    public List<Livraison> findAll() { return List.of(); }
    public Livraison save(Livraison value) { return value; }
}
