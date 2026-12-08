package com.dashboard.finance_api.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TentativasLoginTest {

    private final TentativasLoginService service = new TentativasLoginService();

    @Test
    void contaTrancaNoQuintoErro() {
        String chave = "usuario:3|10.0.0.1";
        for (int i = 0; i < 4; i++) service.registrarFalha(chave);
        assertThat(service.estaBloqueado(chave)).isFalse();
        service.registrarFalha(chave);
        assertThat(service.estaBloqueado(chave)).isTrue();
    }

    @Test
    void ipSoTrancaNoLimiteProprio() {
        String ip = "ip:10.0.0.1";
        for (int i = 0; i < 5; i++) service.registrarFalha(ip);
        assertThat(service.estaBloqueado(ip)).isFalse();
        for (int i = 5; i < TentativasLoginService.MAX_FALHAS_POR_IP; i++) service.registrarFalha(ip);
        assertThat(service.estaBloqueado(ip)).isTrue();
    }

    @Test
    void acertoLimpaAsFalhas() {
        String chave = "usuario:3|10.0.0.1";
        for (int i = 0; i < 4; i++) service.registrarFalha(chave);
        service.registrarSucesso(chave);
        for (int i = 0; i < 4; i++) service.registrarFalha(chave);
        assertThat(service.estaBloqueado(chave)).isFalse();
    }
}
