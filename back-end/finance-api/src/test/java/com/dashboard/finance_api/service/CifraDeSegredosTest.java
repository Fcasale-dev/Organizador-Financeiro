package com.dashboard.finance_api.service;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CifraDeSegredosTest {

    private static String chave(int byteFixo) {
        byte[] bytes = new byte[32];
        java.util.Arrays.fill(bytes, (byte) byteFixo);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private final CifraDeSegredos cifra = new CifraDeSegredos(chave(7));

    @Test
    void cifraEDecifraSemGuardarOTextoAberto() {
        String guardado = cifra.cifrar("SEGREDOFICTICIO234", 5L);
        assertThat(guardado).doesNotContain("SEGREDOFICTICIO234");
        assertThat(cifra.decifrar(guardado, 5L)).isEqualTo("SEGREDOFICTICIO234");
        assertThat(cifra.cifrar("SEGREDOFICTICIO234", 5L)).as("IV novo a cada vez").isNotEqualTo(guardado);
    }

    @Test
    void copiadoParaOutroUsuarioOuAlteradoNaoAbre() {
        String guardado = cifra.cifrar("SEGREDOFICTICIO234", 5L);
        assertThatThrownBy(() -> cifra.decifrar(guardado, 6L)).isInstanceOf(IllegalStateException.class);

        byte[] bytes = Base64.getDecoder().decode(guardado);
        bytes[bytes.length - 1] ^= 1;
        String alterado = Base64.getEncoder().encodeToString(bytes);
        assertThatThrownBy(() -> cifra.decifrar(alterado, 5L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void outraChaveNaoAbre() {
        String guardado = cifra.cifrar("SEGREDOFICTICIO234", 5L);
        assertThatThrownBy(() -> new CifraDeSegredos(chave(8)).decifrar(guardado, 5L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void semChaveFicaIndisponivelEChaveDeTamanhoErradoImpedeASubida() {
        assertThat(new CifraDeSegredos("").configurada()).isFalse();
        assertThat(cifra.configurada()).isTrue();
        assertThatThrownBy(() -> new CifraDeSegredos(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class);
    }
}
