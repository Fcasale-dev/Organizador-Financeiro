package com.dashboard.finance_api.service;

import com.dashboard.finance_api.service.LimiteDeEmailsService.Resultado;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class LimiteDeEmailsTest {

    private final LimiteDeEmailsService limite = new LimiteDeEmailsService();
    private Instant agora = Instant.parse("2026-01-10T12:00:00Z");

    private void passar(Duration tempo) {
        agora = agora.plus(tempo);
        limite.relogio = Clock.fixed(agora, ZoneOffset.UTC);
    }

    @Test
    void segundoPedidoLogoEmSeguidaPrecisaAguardar() {
        passar(Duration.ZERO);
        assertThat(limite.pedirLink("teste@exemplo.local")).isEqualTo(Resultado.LIBERADO);
        passar(Duration.ofSeconds(30));
        assertThat(limite.pedirLink(" TESTE@exemplo.local ")).isEqualTo(Resultado.AGUARDE);
        assertThat(limite.pedirLink("outro@exemplo.local")).isEqualTo(Resultado.LIBERADO);
        passar(LimiteDeEmailsService.INTERVALO_MINIMO);
        assertThat(limite.pedirLink("teste@exemplo.local")).isEqualTo(Resultado.LIBERADO);
    }

    @Test
    void cincoPedidosPorEmailNoDiaDepoisLiberaNoDiaSeguinte() {
        passar(Duration.ZERO);
        for (int i = 0; i < LimiteDeEmailsService.MAX_PEDIDOS_POR_EMAIL_DIA; i++) {
            assertThat(limite.pedirLink("teste@exemplo.local")).as("pedido " + (i + 1)).isEqualTo(Resultado.LIBERADO);
            passar(Duration.ofMinutes(10));
        }
        assertThat(limite.pedirLink("teste@exemplo.local")).isEqualTo(Resultado.LIMITE_DO_DIA);
        passar(Duration.ofHours(24));
        assertThat(limite.pedirLink("teste@exemplo.local")).isEqualTo(Resultado.LIBERADO);
    }

    @Test
    void envioTemTetoDiarioParaOGmailNaoSuspenderAConta() {
        passar(Duration.ZERO);
        for (int i = 0; i < LimiteDeEmailsService.MAX_ENVIOS_DIA; i++) {
            assertThat(limite.podeEnviar()).isTrue();
        }
        assertThat(limite.podeEnviar()).isFalse();
        passar(Duration.ofHours(24).plusSeconds(1));
        assertThat(limite.podeEnviar()).isTrue();
    }

    @Test
    void emailsInventadosEmMassaNaoCrescemSemFim() {
        passar(Duration.ZERO);
        Resultado ultimo = null;
        for (int i = 0; i < 5000; i++) ultimo = limite.pedirLink("inventado" + i + "@exemplo.local");
        assertThat(ultimo).isEqualTo(Resultado.LIMITE_DO_DIA);
    }
}
