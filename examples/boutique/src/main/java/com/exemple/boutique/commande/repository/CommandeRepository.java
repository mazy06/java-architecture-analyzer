package com.exemple.boutique.commande.repository;

import com.exemple.boutique.commande.domain.Commande;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class CommandeRepository {
    public Optional<Commande> findById(Long id) { return Optional.empty(); }
    public List<Commande> findAll() { return List.of(); }
    public Commande save(Commande value) { return value; }
}
