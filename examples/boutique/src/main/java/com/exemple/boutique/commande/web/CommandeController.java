package com.exemple.boutique.commande.web;

import com.exemple.boutique.commande.domain.Commande;
import com.exemple.boutique.commande.service.CommandeService;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CommandeController {
    private final CommandeService commandeService;

    public CommandeController(CommandeService commandeService) {
        this.commandeService = commandeService;
    }

    @Transactional
    public List<Commande> pay(Long id, Long clientId, Long produitId) {
        return List.of(commandeService.pay(id, clientId, produitId));
    }
}
