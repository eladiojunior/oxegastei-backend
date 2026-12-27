package br.com.oxegastei.backend.services;

import java.time.Instant;

import jakarta.enterprise.context.ApplicationScoped;

/** Momento do registro de uma liquidação; substituível nos testes de virada de dia. */
@ApplicationScoped
public class RelogioLiquidacao {

    public Instant agora() {
        return Instant.now();
    }
}
