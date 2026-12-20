package com.exemple.boutique.client.service;

import com.exemple.boutique.client.domain.Client;
import com.exemple.boutique.client.repository.ClientRepository;
import org.springframework.stereotype.Service;

@Service
public class ClientService {
    private final ClientRepository clientRepository;

    public ClientService(ClientRepository clientRepository) {
        this.clientRepository = clientRepository;
    }

    public Client find(Long id) {
        return clientRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Client inconnu"));
    }
}
