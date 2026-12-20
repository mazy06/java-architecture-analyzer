package com.exemple.boutique.paiement.service;

import com.exemple.boutique.commande.domain.Commande;
import com.exemple.boutique.paiement.domain.Paiement;
import com.exemple.boutique.paiement.repository.PaiementRepository;
import org.springframework.stereotype.Service;

@Service
public class PaiementService {
    private final PaiementRepository paiementRepository;

    public PaiementService(PaiementRepository paiementRepository) {
        this.paiementRepository = paiementRepository;
    }

    public void pay(String reference) {
        System.out.println("Paiement " + reference);
        paiementRepository.save(new Paiement());
    }

    public void refund(Commande commande) {
        pay("remboursement " + commande.getNumero());
    }
}
