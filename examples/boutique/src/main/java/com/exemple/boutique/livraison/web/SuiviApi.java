package com.exemple.boutique.livraison.web;

import com.exemple.boutique.livraison.service.LivraisonService;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SuiviApi {
    private final LivraisonService livraisonService;

    public SuiviApi(LivraisonService livraisonService) {
        this.livraisonService = livraisonService;
    }

    public String address(Long commandeId, Long clientId) {
        return livraisonService.prepare(commandeId, clientId).getAdresse();
    }
}
