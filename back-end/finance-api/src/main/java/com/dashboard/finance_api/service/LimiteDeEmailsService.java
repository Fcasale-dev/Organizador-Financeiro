package com.dashboard.finance_api.service;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

@Service
public class LimiteDeEmailsService {
    public static final Duration INTERVALO_MINIMO = Duration.ofMinutes(2);
    static final int MAX_PEDIDOS_POR_EMAIL_DIA = 5;
    // O Gmail suspende a conta que passa de ~500 envios por dia.
    static final int MAX_ENVIOS_DIA = 50;
    private static final Duration DIA = Duration.ofHours(24);

    public enum Resultado { LIBERADO, AGUARDE, LIMITE_DO_DIA }

    Clock relogio = Clock.systemUTC();

    private final Map<String, Deque<Instant>> pedidosPorEmail = new HashMap<>();
    private final Deque<Instant> envios = new ArrayDeque<>();

    // Conta o pedido exista o e-mail ou não: a resposta não pode revelar quem está cadastrado.
    public synchronized Resultado pedirLink(String email) {
        Instant agora = relogio.instant();
        Instant corte = agora.minus(DIA);
        pedidosPorEmail.values().forEach(pedidos -> descartarAntigos(pedidos, corte));
        pedidosPorEmail.values().removeIf(Deque::isEmpty);

        Deque<Instant> pedidos = pedidosPorEmail.computeIfAbsent(email.trim().toLowerCase(), k -> new ArrayDeque<>());
        if (!pedidos.isEmpty() && pedidos.peekLast().plus(INTERVALO_MINIMO).isAfter(agora)) return Resultado.AGUARDE;
        if (pedidos.size() >= MAX_PEDIDOS_POR_EMAIL_DIA) return Resultado.LIMITE_DO_DIA;
        // Teto de chaves: e-mails inventados em massa não podem encher a memória.
        if (pedidos.isEmpty() && pedidosPorEmail.size() > MAX_ENVIOS_DIA * 20) return Resultado.LIMITE_DO_DIA;
        pedidos.addLast(agora);
        return Resultado.LIBERADO;
    }

    public synchronized boolean podeEnviar() {
        Instant agora = relogio.instant();
        descartarAntigos(envios, agora.minus(DIA));
        if (envios.size() >= MAX_ENVIOS_DIA) return false;
        envios.addLast(agora);
        return true;
    }

    private static void descartarAntigos(Deque<Instant> instantes, Instant corte) {
        while (!instantes.isEmpty() && instantes.peekFirst().isBefore(corte)) instantes.pollFirst();
    }
}
