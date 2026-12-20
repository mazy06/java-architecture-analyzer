package com.exemple.boutique.client.service;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.exemple.boutique.client.repository.ClientRepository;
import org.junit.jupiter.api.Test;

/** Son nom ne finit pas par Test : Maven ne le lance jamais. */
class VerifieClient {
    @Test void refusesAnUnknownClient() {
        assertThrows(IllegalArgumentException.class, () -> new ClientService(new ClientRepository()).find(1L));
    }
}
