package com.dashboard.finance_api.leitura;

import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.ProcessamentoService;
import com.dashboard.finance_api.util.ErroNegocio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeituraDeExtratosTest {

    private ProcessamentoService processamento;
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void preparar() {
        processamento = new ProcessamentoService();
        ReflectionTestUtils.setField(processamento, "mensagens", Textos.mensagens());
        usuario.setNome("Fulano");
    }

    private List<Transacoes> ler(String arquivo, TipoOrigem origem) {
        return processamento.processarExtratoPdf(
                new MockMultipartFile("file", arquivo, "application/pdf", Textos.arquivoDeTeste(arquivo)), usuario, origem);
    }

    private static BigDecimal soma(List<Transacoes> lista, TipoTransacao tipo) {
        return lista.stream().filter(t -> t.getTipoTransacao() == tipo).map(Transacoes::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @ParameterizedTest(name = "{0}: {1} linhas, entrou {2}, saiu {3}")
    @CsvSource({
            "extrato-conta-teste-agosto-2025.pdf,     11, 4800.00, 3014.45",
            "extrato-conta-teste-dezembro-2025.pdf,   11, 4800.00, 7781.40",
            "extrato-conta-teste-marco-2025.pdf,       9, 4800.00, 2978.25",
            "extrato-conta-teste-novembro-2026.pdf,   15, 5850.00, 4122.45",
            "extrato-conta-teste-outubro-2026.pdf,     9, 6350.00, 2083.05",
            "extrato-santander-consolidado-teste-junho-2026.pdf, 16, 5171.59, 2330.32",
            "fatura-cartao-teste-casos-12-2026.pdf,   10, 134.90,  291.45",
            "fatura-cartao-teste-vencimento-11-2026.pdf, 5, 0,     484.15"
    })
    void leCadaExtratoComOsTotaisCertos(String arquivo, int linhas, String entrou, String saiu) {
        TipoOrigem origem = arquivo.startsWith("fatura") ? TipoOrigem.CARTAO_CREDITO : TipoOrigem.CONTA_BANCARIA;
        List<Transacoes> lidas = ler(arquivo, origem);

        assertThat(lidas).hasSize(linhas);
        assertThat(soma(lidas, TipoTransacao.ENTRADA)).isEqualByComparingTo(entrou);
        assertThat(soma(lidas, TipoTransacao.SAIDA)).isEqualByComparingTo(saiu);
    }

    @ParameterizedTest(name = "{0} com o tipo trocado é recusado")
    @CsvSource({
            "extrato-conta-teste-agosto-2025.pdf",
            "extrato-conta-teste-dezembro-2025.pdf",
            "extrato-conta-teste-marco-2025.pdf",
            "extrato-conta-teste-novembro-2026.pdf",
            "extrato-conta-teste-outubro-2026.pdf",
            "extrato-santander-consolidado-teste-junho-2026.pdf",
            "fatura-cartao-teste-casos-12-2026.pdf",
            "fatura-cartao-teste-vencimento-11-2026.pdf"
    })
    void tipoTrocadoERecusado(String arquivo) {
        TipoOrigem trocado = arquivo.startsWith("fatura") ? TipoOrigem.CONTA_BANCARIA : TipoOrigem.CARTAO_CREDITO;
        assertThatThrownBy(() -> ler(arquivo, trocado))
                .isInstanceOf(ErroNegocio.class)
                .hasMessage(trocado == TipoOrigem.CARTAO_CREDITO ? "erro.tipo.parece.conta" : "erro.tipo.parece.cartao");
    }

    @Test
    void extratoDaContaReconhecePixBoletoEDebito() {
        List<Transacoes> lidas = ler("extrato-conta-teste-novembro-2026.pdf", TipoOrigem.CONTA_BANCARIA);

        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDescricao()).contains("PIX RECEBIDO");
            assertThat(t.getTipoTransacao()).isEqualTo(TipoTransacao.ENTRADA);
            assertThat(t.getTipoOrigem()).isEqualTo(TipoOrigem.PIX);
        });
        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDescricao()).contains("PAGAMENTO DE BOLETO");
            assertThat(t.getTipoOrigem()).isEqualTo(TipoOrigem.BOLETO);
        });
        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDescricao()).contains("PAGAMENTO FATURA CARTAO");
            assertThat(t.getAmount()).isEqualByComparingTo("484.15");
            assertThat(t.getDataGasto()).isEqualTo(LocalDate.of(2026, 11, 10));
        });
    }

    @Test
    void faturaComEstornoIofAnuidadeEParcela() {
        List<Transacoes> lidas = ler("fatura-cartao-teste-casos-12-2026.pdf", TipoOrigem.CARTAO_CREDITO);

        assertThat(lidas).allSatisfy(t -> {
            assertThat(t.getTipoOrigem()).isEqualTo(TipoOrigem.CARTAO_CREDITO);
            assertThat(t.getDataGasto()).isEqualTo(LocalDate.of(2026, 12, 10));
        });
        assertThat(lidas).filteredOn(t -> t.getTipoTransacao() == TipoTransacao.ENTRADA)
                .extracting(Transacoes::getDescricao)
                .anyMatch(d -> d.startsWith("ESTORNO LOJA ONLINE"))
                .anyMatch(d -> d.startsWith("AJUSTE LOJA"))
                .anyMatch(d -> d.startsWith("DEVOLUCAO MERCADO"));
        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDescricao()).isEqualTo("IOF TRANSACOES EXTERIOR");
            assertThat(t.getAmount()).isEqualByComparingTo("0.61");
        });
        assertThat(lidas).anySatisfy(t -> assertThat(t.getDescricao()).isEqualTo("ANUIDADE CARTAO CREDITO"));
        assertThat(lidas).anySatisfy(t -> assertThat(t.getDescricao()).isEqualTo("ENCARGOS DE ATRASO"));
        assertThat(lidas).anySatisfy(t -> assertThat(t.getDescricao()).isEqualTo("CURSO FICTICIO 04/12 (compra em 20/08/2026)"));
    }
}
