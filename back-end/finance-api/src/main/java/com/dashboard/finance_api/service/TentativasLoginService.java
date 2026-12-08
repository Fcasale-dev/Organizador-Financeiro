package com.dashboard.finance_api.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TentativasLoginService {
    private static final int MAX_FALHAS = 5;
    // Bem maior que o limite por conta: um IP pode ser compartilhado (mesma rede, proxy).
    static final int MAX_FALHAS_POR_IP = 30;
    private static final Duration BLOQUEIO = Duration.ofMinutes(15);
    private static final int LIMITE_REGISTROS = 14_085;

    private record Registro(int falhas, Instant ultimaFalha, Instant bloqueadoAte) {
    }

    private final Map<String, Registro> registros = new ConcurrentHashMap<>();

    public boolean estaBloqueado(String chave) {
        Registro r = registros.get(chave);
        return r != null && r.bloqueadoAte() != null && Instant.now().isBefore(r.bloqueadoAte());
    }

    public void registrarFalha(String chave) {
        Instant agora = Instant.now();
        if (registros.size() > LIMITE_REGISTROS) {
            registros.values().removeIf(r -> r.ultimaFalha().plus(BLOQUEIO).isBefore(agora));
        }
        int limite = chave.startsWith("ip:") ? MAX_FALHAS_POR_IP : MAX_FALHAS;
        registros.compute(chave, (k, r) -> {
            boolean expirado = r == null || r.ultimaFalha().plus(BLOQUEIO).isBefore(agora);
            int falhas = expirado ? 1 : r.falhas() + 1;
            Instant bloqueadoAte = falhas >= limite ? agora.plus(BLOQUEIO) : null;
            return new Registro(falhas, agora, bloqueadoAte);
        });
    }

    public void registrarSucesso(String chave) {
        registros.remove(chave);
    }
}
