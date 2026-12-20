package com.exemple.boutique.paiement.repository;

import com.exemple.boutique.paiement.domain.Paiement;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class PaiementRepository {
    public Optional<Paiement> findById(Long id) { return Optional.empty(); }
    public List<Paiement> findAll() { return List.of(); }
    public Paiement save(Paiement value) { return value; }
}
