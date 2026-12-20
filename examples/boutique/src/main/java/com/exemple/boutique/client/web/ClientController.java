package com.exemple.boutique.client.web;

import com.exemple.boutique.client.domain.Client;
import com.exemple.boutique.client.service.ClientService;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ClientController {
    private final ClientService clientService;

    public ClientController(ClientService clientService) {
        this.clientService = clientService;
    }

    public ClientDto find(Long id) {
        Client client = clientService.find(id);
        return new ClientDto(client.getId(), client.getEmail());
    }
}
