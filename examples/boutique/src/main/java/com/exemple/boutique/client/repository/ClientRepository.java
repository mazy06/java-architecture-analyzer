package com.exemple.boutique.client.repository;

import com.exemple.boutique.client.domain.Client;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class ClientRepository {
    public Optional<Client> findById(Long id) { return Optional.empty(); }
    public List<Client> findAll() { return List.of(); }
    public Client save(Client value) { return value; }
}
