package com.exemple.boutique.commande.service;

import com.exemple.boutique.commande.domain.Commande;
import com.exemple.boutique.commande.repository.CommandeRepository;
import com.exemple.boutique.client.repository.ClientRepository;
import com.exemple.boutique.produit.service.ProduitService;
import com.exemple.boutique.paiement.service.PaiementService;
import org.springframework.stereotype.Service;

@Service
public class CommandeService {
    private final CommandeRepository commandeRepository;
    private final ClientRepository clientRepository;
    private final ProduitService produitService;
    private final PaiementService paiementService;

    public CommandeService(CommandeRepository commandeRepository, ClientRepository clientRepository, ProduitService produitService, PaiementService paiementService) {
        this.commandeRepository = commandeRepository;
        this.clientRepository = clientRepository;
        this.produitService = produitService;
        this.paiementService = paiementService;
    }

    public Commande pay(Long id, Long clientId, Long produitId) {
        clientRepository.findById(clientId).orElseThrow();
        produitService.find(produitId);
        Commande commande = commandeRepository.findById(id).orElseThrow();
        paiementService.pay(commande.getNumero());
        return commande;
    }

    public String status(Long id) {
        return commandeRepository.findById(id).map(Commande::getNumero).orElse("inconnue");
    }
}
