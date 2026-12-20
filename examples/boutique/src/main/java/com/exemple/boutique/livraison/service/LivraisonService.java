package com.exemple.boutique.livraison.service;

import com.exemple.boutique.livraison.domain.Livraison;
import com.exemple.boutique.livraison.repository.LivraisonRepository;
import com.exemple.boutique.commande.service.CommandeService;
import com.exemple.boutique.client.service.ClientService;
import org.springframework.stereotype.Service;

@Service
public class LivraisonService {
    private final LivraisonRepository livraisonRepository;
    private final CommandeService commandeService;
    private final ClientService clientService;

    public LivraisonService(LivraisonRepository livraisonRepository, CommandeService commandeService, ClientService clientService) {
        this.livraisonRepository = livraisonRepository;
        this.commandeService = commandeService;
        this.clientService = clientService;
    }

    public Livraison prepare(Long commandeId, Long clientId) {
        commandeService.status(commandeId);
        clientService.find(clientId);
        return livraisonRepository.save(new Livraison());
    }
}
