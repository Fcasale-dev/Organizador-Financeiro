package com.dashboard.finance_api.duplicados;

import com.dashboard.finance_api.apoio.BancoFalso;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.TransacoesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static com.dashboard.finance_api.apoio.BancoFalso.extrato;
import static com.dashboard.finance_api.apoio.BancoFalso.tx;
import static org.assertj.core.api.Assertions.assertThat;

class ManualPagamentoTest {

    private BancoFalso banco;
    private TransacoesService service;

    @BeforeEach
    void preparar() {
        banco = new BancoFalso();
        service = banco.service;
    }

    private Transacoes lancarAMao(String data, String descricao, String valor, TipoTransacao tipo, TipoOrigem origem) {
        Transacoes t = tx(data, descricao, valor, tipo, origem);
        return service.ligarAoPagamento(service.salvar(t));
    }

    private List<Transacoes> enviarExtrato(String nome, List<Transacoes> linhas) {
        return service.salvarSemDuplicar(new ArrayList<>(linhas), banco.usuario, nome, "EXTRATO_PDF");
    }

    private BigDecimal totalDeSaidas() {
        return banco.transacoes.stream()
                .filter(t -> t.getTipoTransacao() == TipoTransacao.SAIDA)
                .filter(t -> t.getStatus() == StatusTransacao.CONFIRMADA && t.getPagamentoId() == null)
                .map(Transacoes::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void pixAMaoLigaQuandoOExtratoChega() {
        Transacoes manual = lancarAMao("2026-11-10", "presente", "80.00", TipoTransacao.SAIDA, TipoOrigem.PIX);
        assertThat(manual.getPagamentoId()).isNull();

        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-10;PIX ENVIADO FULANO;80.00")).get(0);

        assertThat(manual.getPagamentoId()).isEqualTo(linha.getId());
        assertThat(totalDeSaidas()).isEqualByComparingTo("80.00");
    }

    @Test
    void boletoAMaoDepoisDoExtratoLigaNaHora() {
        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-12;PAGAMENTO DE BOLETO;150.00")).get(0);

        Transacoes manual = lancarAMao("2026-11-11", "conta de luz", "150.00", TipoTransacao.SAIDA, TipoOrigem.BOLETO);

        assertThat(manual.getPagamentoId()).isEqualTo(linha.getId());
        assertThat(totalDeSaidas()).isEqualByComparingTo("150.00");
    }

    @Test
    void dinheiroNuncaLiga() {
        lancarAMao("2026-11-10", "feira", "30.00", TipoTransacao.SAIDA, TipoOrigem.DINHEIRO);
        enviarExtrato("novembro.pdf", extrato("2026-11-10;COMPRA QUALQUER;30.00"));

        assertThat(banco.transacoes).allMatch(t -> t.getPagamentoId() == null);
        assertThat(totalDeSaidas()).isEqualByComparingTo("60.00");
    }

    @Test
    void entradaAMaoLigaComEntradaDoExtrato() {
        Transacoes manual = lancarAMao("2026-11-05", "venda bicicleta", "500.00", TipoTransacao.ENTRADA, TipoOrigem.PIX);
        Transacoes linha = enviarExtrato("novembro.pdf", List.of(
                tx("2026-11-05", "PIX RECEBIDO", "500.00", TipoTransacao.ENTRADA, TipoOrigem.CONTA_BANCARIA))).get(0);

        assertThat(manual.getPagamentoId()).isEqualTo(linha.getId());
    }

    @Test
    void naoLigaComTipoValorOuDataDiferentes() {
        Transacoes manual = lancarAMao("2026-11-10", "presente", "80.00", TipoTransacao.SAIDA, TipoOrigem.PIX);
        enviarExtrato("novembro.pdf", List.of(
                tx("2026-11-10", "PIX RECEBIDO", "80.00", TipoTransacao.ENTRADA, TipoOrigem.CONTA_BANCARIA),
                tx("2026-11-10", "PIX ENVIADO", "80.01", TipoTransacao.SAIDA, TipoOrigem.CONTA_BANCARIA),
                tx("2026-11-20", "PIX ENVIADO", "80.00", TipoTransacao.SAIDA, TipoOrigem.CONTA_BANCARIA)));

        assertThat(manual.getPagamentoId()).isNull();
    }

    @Test
    void cartaoAMaoLigaPelaDataDaCompraNaFatura() {
        Transacoes manual = lancarAMao("2026-10-20", "fone de ouvido", "120.00", TipoTransacao.SAIDA, TipoOrigem.CARTAO_CREDITO);

        Transacoes linha = enviarExtrato("fatura.pdf", List.of(
                tx("2026-11-15", "LOJA ELETRONICOS (compra em 20/10/2026)", "120.00",
                        TipoTransacao.SAIDA, TipoOrigem.CARTAO_CREDITO))).get(0);

        assertThat(manual.getPagamentoId()).isEqualTo(linha.getId());
    }

    @Test
    void faturaJaImportadaLigaComCartaoLancadoDepois() {
        Transacoes linha = enviarExtrato("fatura.pdf", List.of(
                tx("2026-11-15", "LOJA ELETRONICOS (compra em 20/10/2026)", "120.00",
                        TipoTransacao.SAIDA, TipoOrigem.CARTAO_CREDITO))).get(0);

        Transacoes manual = lancarAMao("2026-10-20", "fone de ouvido", "120.00", TipoTransacao.SAIDA, TipoOrigem.CARTAO_CREDITO);

        assertThat(manual.getPagamentoId()).isEqualTo(linha.getId());
    }

    @Test
    void apagarOExtratoSoltaOLancamento() {
        Transacoes manual = lancarAMao("2026-11-10", "presente", "80.00", TipoTransacao.SAIDA, TipoOrigem.PIX);
        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-10;PIX ENVIADO FULANO;80.00")).get(0);
        assertThat(manual.getPagamentoId()).isEqualTo(linha.getId());

        service.apagarImportacao(linha.getImportacao());

        assertThat(manual.getPagamentoId()).isNull();
    }
}
