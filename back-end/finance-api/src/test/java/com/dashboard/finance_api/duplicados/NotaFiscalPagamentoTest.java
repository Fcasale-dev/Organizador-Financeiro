package com.dashboard.finance_api.duplicados;

import com.dashboard.finance_api.apoio.BancoFalso;
import com.dashboard.finance_api.entity.Categorias;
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

class NotaFiscalPagamentoTest {

    private BancoFalso banco;
    private TransacoesService service;
    private int fotos = 0;

    @BeforeEach
    void preparar() {
        banco = new BancoFalso();
        service = banco.service;
    }

    private Transacoes enviarNota(String data, String descricao, String valor) {
        Transacoes nota = tx(data, descricao, valor, TipoTransacao.SAIDA, TipoOrigem.NOTA_FISCAL);
        nota.setStatus(StatusTransacao.PENDENTE);
        fotos++;
        return service.salvarDocumento(nota, banco.usuario, "nota" + fotos + ".jpg", "NOTA_FISCAL", "hash" + fotos).salva();
    }

    private List<Transacoes> enviarExtrato(String nome, List<Transacoes> linhas) {
        return service.salvarSemDuplicar(new ArrayList<>(linhas), banco.usuario, nome, "EXTRATO_PDF");
    }

    private BigDecimal totalDeSaidas() {
        return banco.transacoes.stream()
                .filter(t -> t.getStatus() == StatusTransacao.CONFIRMADA && t.getPagamentoId() == null)
                .map(Transacoes::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void notaAntesDoExtratoLigaQuandoOExtratoChega() {
        Transacoes nota = enviarNota("2026-11-10", "laranjinha", "12.50");
        assertThat(nota.getPagamentoId()).isNull();

        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-11;COMPRA HORTIFRUTI;12.50")).get(0);

        assertThat(nota.getPagamentoId()).isEqualTo(linha.getId());
        assertThat(nota.getStatus()).isEqualTo(StatusTransacao.CONFIRMADA);
        assertThat(totalDeSaidas()).isEqualByComparingTo("12.50");
    }

    @Test
    void notaDepoisDoExtratoLigaNaHora() {
        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-12;COMPRA HORTIFRUTI;12.50")).get(0);

        Transacoes nota = enviarNota("2026-11-10", "laranjinha", "12.50");

        assertThat(nota.getPagamentoId()).isEqualTo(linha.getId());
        assertThat(totalDeSaidas()).isEqualByComparingTo("12.50");
    }

    @Test
    void naoLigaComValorDiferenteNemComDataLonge() {
        enviarExtrato("novembro.pdf", extrato("2026-11-10;CENTAVO A MENOS;12.49", "2026-11-20;MUITO DEPOIS;30.00",
                "2026-11-05;DOIS DIAS ANTES;40.00"));

        assertThat(enviarNota("2026-11-10", "laranjinha", "12.50").getPagamentoId()).isNull();
        assertThat(enviarNota("2026-11-14", "pão", "30.00").getPagamentoId()).isNull();
        assertThat(enviarNota("2026-11-07", "queijo", "40.00").getPagamentoId()).isNull();
    }

    @Test
    void ligaAteQuatroDiasDepoisEUmDiaAntes() {
        enviarExtrato("novembro.pdf", extrato("2026-11-14;QUATRO DIAS DEPOIS;30.00", "2026-11-09;UM DIA ANTES;40.00"));

        assertThat(enviarNota("2026-11-10", "pão", "30.00").getPagamentoId()).isNotNull();
        assertThat(enviarNota("2026-11-10", "queijo", "40.00").getPagamentoId()).isNotNull();
    }

    @Test
    void apagarOExtratoSoltaANotaQueVoltaAContar() {
        Transacoes nota = enviarNota("2026-11-10", "laranjinha", "12.50");
        enviarExtrato("novembro.pdf", extrato("2026-11-10;COMPRA HORTIFRUTI;12.50"));
        assertThat(nota.getPagamentoId()).isNotNull();

        service.apagarImportacao(banco.importacao("novembro.pdf"));

        assertThat(nota.getPagamentoId()).isNull();
        assertThat(totalDeSaidas()).isEqualByComparingTo("12.50");

        enviarExtrato("novembro.pdf", extrato("2026-11-10;COMPRA HORTIFRUTI;12.50"));
        assertThat(nota.getPagamentoId()).isNotNull();
        assertThat(totalDeSaidas()).isEqualByComparingTo("12.50");
    }

    @Test
    void apagarUmaLinhaSoltaANota() {
        Transacoes nota = enviarNota("2026-11-10", "laranjinha", "12.50");
        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-10;COMPRA HORTIFRUTI;12.50")).get(0);

        service.deletar(linha);

        assertThat(nota.getPagamentoId()).isNull();
    }

    @Test
    void duasComprasDeMesmoValorCadaNotaNaSuaLinha() {
        Transacoes segunda = enviarNota("2026-11-08", "café do dia 8", "8.00");
        Transacoes primeira = enviarNota("2026-11-03", "café do dia 3", "8.00");

        List<Transacoes> linhas = enviarExtrato("novembro.pdf", extrato("2026-11-03;CAFETERIA;8.00", "2026-11-08;CAFETERIA;8.00"));

        assertThat(primeira.getPagamentoId()).isEqualTo(linhas.get(0).getId());
        assertThat(segunda.getPagamentoId()).isEqualTo(linhas.get(1).getId());
        assertThat(totalDeSaidas()).isEqualByComparingTo("16.00");
    }

    @Test
    void umaLinhaSoPagaUmaNota() {
        enviarExtrato("novembro.pdf", extrato("2026-11-10;CAFETERIA;8.00"));

        assertThat(enviarNota("2026-11-10", "café", "8.00").getPagamentoId()).isNotNull();
        assertThat(enviarNota("2026-11-10", "outro café", "8.00").getPagamentoId()).isNull();
    }

    @Test
    void aCategoriaDaNotaPassaParaOPagamento() {
        Categorias mercado = new Categorias();
        mercado.setNomeCategoria("Mercado");
        Transacoes nota = tx("2026-11-10", "laranjinha", "12.50", TipoTransacao.SAIDA, TipoOrigem.NOTA_FISCAL);
        nota.setCategoria(mercado);
        service.salvarDocumento(nota, banco.usuario, "nota.jpg", "NOTA_FISCAL", "h1");

        Transacoes linha = enviarExtrato("novembro.pdf", extrato("2026-11-10;COMPRA HORTIFRUTI;12.50")).get(0);

        assertThat(linha.getCategoria()).isSameAs(mercado);
    }

    @Test
    void comprovanteDePixTambemPagaANota() {
        Transacoes nota = enviarNota("2026-11-10", "feira", "25.00");

        Transacoes pix = tx("2026-11-10", "PIX FEIRANTE", "25.00", TipoTransacao.SAIDA, TipoOrigem.PIX);
        Transacoes comprovante = service.salvarDocumento(pix, banco.usuario, "pix.pdf", "COMPROVANTE", "h-pix").salva();

        assertThat(nota.getPagamentoId()).isEqualTo(comprovante.getId());
    }

    @Test
    void compraNaFaturaDoCartaoPagaANota() {
        Transacoes nota = enviarNota("2026-11-10", "tênis", "199.90");

        Transacoes compra = enviarExtrato("fatura.pdf", List.of(
                tx("2026-11-10", "LOJA ESPORTES", "199.90", TipoTransacao.SAIDA, TipoOrigem.CARTAO_CREDITO))).get(0);

        assertThat(nota.getPagamentoId()).isEqualTo(compra.getId());
    }

    @Test
    void faturaComVencimentoDepoisLigaPelaDataDaCompra() {
        Transacoes nota = enviarNota("2026-10-28", "mochila", "89.90");

        Transacoes compra = enviarExtrato("fatura.pdf", List.of(
                tx("2026-11-20", "LOJA MALAS (compra em 28/10/2026)", "89.90",
                        TipoTransacao.SAIDA, TipoOrigem.CARTAO_CREDITO))).get(0);

        assertThat(nota.getPagamentoId()).isEqualTo(compra.getId());
    }

    @Test
    void entradaNaoLigaComNota() {
        enviarExtrato("novembro.pdf", List.of(
                tx("2026-11-10", "PIX RECEBIDO", "12.50", TipoTransacao.ENTRADA, TipoOrigem.PIX)));

        assertThat(enviarNota("2026-11-10", "laranjinha", "12.50").getPagamentoId()).isNull();
    }
}
