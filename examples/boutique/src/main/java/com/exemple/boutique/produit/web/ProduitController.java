package com.exemple.boutique.produit.web;

import com.exemple.boutique.produit.repository.ProduitRepository;
import com.exemple.boutique.produit.service.ProduitService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProduitController {
    @Autowired private ProduitService produitService;
    @Autowired private ProduitRepository produitRepository;

    public String name(Long id) { return produitService.find(id).getNom(); }
    public int count() { return produitRepository.findAll().size(); }
}
