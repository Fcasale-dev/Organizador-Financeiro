package com.dashboard.finance_api.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DadosSensiveisTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "PIX ENVIADO FULANO 123.456.789-00     | PIX ENVIADO FULANO ***.***.***-**",
            "PIX ENVIADO FULANO 12345678900        | PIX ENVIADO FULANO ***.***.***-**",
            "PIX12345678900 FULANO                 | PIX***.***.***-** FULANO",
            "CPF 123456789-00                      | CPF ***.***.***-**",
            "CPF 123.456.789.00                    | CPF ***.***.***-**",
            "PIX RECEBIDO ***.456.789-**           | PIX RECEBIDO ***.***.***-**",
            "PIX RECEBIDO •••.456.789-••           | PIX RECEBIDO ***.***.***-**",
            "TED AG 1234 CONTA 12345-6             | TED AG **** CONTA ****",
            "COMPRA CARTAO 4111 1111 1111 1234     | COMPRA CARTAO **** 1234"
    })
    void escondeDadoPessoal(String original, String esperado) {
        assertThat(DadosSensiveis.mascarar(original.trim())).isEqualTo(esperado.trim());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "MERCADO FICTICIO LTDA",
            "PAGAMENTO BOLETO 2025",
            "CNPJ 12.345.678/0001-90",
            "PIX E12345678202501011200abcdefghijk",
            "PEDIDO 1234567890",
            "NOTA 352501123456780001905500100000012310000012345"
    })
    void naoMexeNoQueNaoEDadoPessoal(String texto) {
        assertThat(DadosSensiveis.mascarar(texto)).isEqualTo(texto);
    }
}
