package com.dashboard.finance_api.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class TotpServiceTest {

    private final TotpService totp = new TotpService();
    // Segredo dos vetores de teste da RFC 6238 (apêndice B), em ASCII.
    private static final byte[] SEGREDO_RFC = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    private void relogioEm(long segundos) {
        totp.relogio = Clock.fixed(Instant.ofEpochSecond(segundos), ZoneOffset.UTC);
    }

    @Test
    void bateComOsVetoresDaRfc6238() {
        // A RFC dá 8 dígitos; os apps usam os 6 últimos.
        assertThat(TotpService.codigo(SEGREDO_RFC, 59 / 30)).isEqualTo("287082");
        assertThat(TotpService.codigo(SEGREDO_RFC, 1111111109L / 30)).isEqualTo("081804");
        assertThat(TotpService.codigo(SEGREDO_RFC, 1234567890L / 30)).isEqualTo("005924");
        assertThat(TotpService.codigo(SEGREDO_RFC, 2000000000L / 30)).isEqualTo("279037");
    }

    @Test
    void base32IdaEVolta() {
        String segredo = TotpService.base32(SEGREDO_RFC);
        assertThat(segredo).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(TotpService.deBase32(segredo)).isEqualTo(SEGREDO_RFC);
        assertThat(totp.gerarSegredo()).hasSize(32).matches("[A-Z2-7]+");
    }

    @Test
    void aceitaUmIntervaloParaCadaLadoENaoMais() {
        String segredo = TotpService.base32(SEGREDO_RFC);
        relogioEm(1111111109L);
        long passo = 1111111109L / 30;
        assertThat(totp.verificar(segredo, TotpService.codigo(SEGREDO_RFC, passo), null)).isEqualTo(passo);
        assertThat(totp.verificar(segredo, TotpService.codigo(SEGREDO_RFC, passo - 1), null)).isEqualTo(passo - 1);
        assertThat(totp.verificar(segredo, TotpService.codigo(SEGREDO_RFC, passo + 1), null)).isEqualTo(passo + 1);
        assertThat(totp.verificar(segredo, TotpService.codigo(SEGREDO_RFC, passo - 2), null)).isEqualTo(-1);
        assertThat(totp.verificar(segredo, TotpService.codigo(SEGREDO_RFC, passo + 2), null)).isEqualTo(-1);
    }

    @Test
    void mesmoCodigoNaoValeDuasVezes() {
        String segredo = TotpService.base32(SEGREDO_RFC);
        relogioEm(1111111109L);
        long passo = 1111111109L / 30;
        String codigo = TotpService.codigo(SEGREDO_RFC, passo);
        assertThat(totp.verificar(segredo, codigo, passo)).isEqualTo(-1);
        assertThat(totp.verificar(segredo, TotpService.codigo(SEGREDO_RFC, passo - 1), passo)).isEqualTo(-1);
    }

    @Test
    void recusaFormatoErrado() {
        String segredo = TotpService.base32(SEGREDO_RFC);
        relogioEm(59);
        assertThat(totp.verificar(segredo, "28708", null)).isEqualTo(-1);
        assertThat(totp.verificar(segredo, "2870821", null)).isEqualTo(-1);
        assertThat(totp.verificar(segredo, "abcdef", null)).isEqualTo(-1);
        assertThat(totp.verificar(segredo, null, null)).isEqualTo(-1);
    }

    @Test
    void linkParaOAppTemOsParametrosQueOsAutenticadoresLeem() {
        assertThat(totp.linkParaOApp("ABC234", "teste@exemplo.local"))
                .isEqualTo("otpauth://totp/Organizador%3Ateste%40exemplo.local?secret=ABC234&issuer=Organizador&algorithm=SHA1&digits=6&period=30");
    }
}
