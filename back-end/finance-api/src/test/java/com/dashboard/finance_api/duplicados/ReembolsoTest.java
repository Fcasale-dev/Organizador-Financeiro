package com.dashboard.finance_api.duplicados;

import com.dashboard.finance_api.apoio.BancoFalso;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.TransacoesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.dashboard.finance_api.apoio.BancoFalso.tx;
import static org.assertj.core.api.Assertions.assertThat;

class ReembolsoTest {

    private BancoFalso banco;
    private TransacoesService service;

    @BeforeEach
    void preparar() {
        banco = new BancoFalso();
        service = banco.service;
    }

    private List<Transacoes> enviar(String nome, Transacoes... linhas) {
        return service.salvarSemDuplicar(new ArrayList<>(List.of(linhas)), banco.usuario, nome, "EXTRATO_PDF");
    }

    private static Transacoes fatura(String vencimento, String descricao, String compraEm, String valor, TipoTransacao tipo) {
        return tx(vencimento, descricao + " (compra em " + compraEm + ")", valor, tipo, TipoOrigem.CARTAO_CREDITO);
    }

    private List<String> queContam() {
        Set<Long> reembolsadas = banco.transacoes.stream().map(Transacoes::getEstornoDe).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return banco.transacoes.stream()
                .filter(t -> t.getPagamentoId() == null && t.getEstornoDe() == null && !reembolsadas.contains(t.getId()))
                .map(Transacoes::getDescricao).toList();
    }

    @Test
    void compraNumaFaturaEReembolsoNaSeguinteSeAnulam() {
        Transacoes compra = enviar("fatura-dez.pdf",
                fatura("2026-12-10", "LOJA ELETRONICOS EXEMPLO", "27/11/2026", "2000.00", TipoTransacao.SAIDA),
                fatura("2026-12-10", "PADARIA FICTICIA", "28/11/2026", "15.00", TipoTransacao.SAIDA)).get(0);

        Transacoes reembolso = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "05/12/2026", "2000.00", TipoTransacao.ENTRADA)).get(0);

        assertThat(reembolso.getEstornoDe()).isEqualTo(compra.getId());
        assertThat(queContam()).containsExactly("PADARIA FICTICIA (compra em 28/11/2026)");
    }

    @Test
    void naMesmaFaturaTambemLiga() {
        List<Transacoes> linhas = enviar("fatura.pdf",
                fatura("2026-12-10", "LOJA ONLINE EXEMPLO", "03/11/2026", "89.90", TipoTransacao.SAIDA),
                fatura("2026-12-10", "ESTORNO LOJA ONLINE EXEMPLO", "08/11/2026", "89.90", TipoTransacao.ENTRADA));

        assertThat(linhas.get(1).getEstornoDe()).isEqualTo(linhas.get(0).getId());
    }

    @Test
    void faturaDoReembolsoImportadaAntesDaDaCompraLigaDoMesmoJeito() {
        Transacoes reembolso = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "05/12/2026", "2000.00", TipoTransacao.ENTRADA)).get(0);
        Transacoes compra = enviar("fatura-dez.pdf",
                fatura("2026-12-10", "LOJA ELETRONICOS EXEMPLO", "27/11/2026", "2000.00", TipoTransacao.SAIDA)).get(0);

        assertThat(reembolso.getEstornoDe()).isEqualTo(compra.getId());
    }

    @Test
    void reembolsoParcialNaoLiga() {
        enviar("fatura-dez.pdf", fatura("2026-12-10", "LOJA ELETRONICOS EXEMPLO", "27/11/2026", "2000.00", TipoTransacao.SAIDA));
        Transacoes reembolso = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "05/12/2026", "1800.00", TipoTransacao.ENTRADA)).get(0);

        assertThat(reembolso.getEstornoDe()).isNull();
    }

    @Test
    void nomeDiferenteNaoLiga() {
        enviar("fatura-dez.pdf", fatura("2026-12-10", "LOJA ELETRONICOS EXEMPLO", "27/11/2026", "50.00", TipoTransacao.SAIDA));
        Transacoes reembolso = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO RESTAURANTE QUALQUER", "05/12/2026", "50.00", TipoTransacao.ENTRADA)).get(0);

        assertThat(reembolso.getEstornoDe()).isNull();
    }

    @Test
    void compraAntigaDemaisNaoLiga() {
        enviar("fatura-jun.pdf", fatura("2026-06-10", "LOJA ELETRONICOS EXEMPLO", "20/05/2026", "300.00", TipoTransacao.SAIDA));
        Transacoes reembolso = enviar("fatura-dez.pdf",
                fatura("2026-12-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "01/12/2026", "300.00", TipoTransacao.ENTRADA)).get(0);

        assertThat(reembolso.getEstornoDe()).isNull();
    }

    @Test
    void naContaPrecisaDizerQueEReembolso() {
        Transacoes compra = enviar("conta-nov.pdf",
                tx("2026-11-28", "COMPRA DEBITO LOJA MOVEIS EXEMPLO", "700.00", TipoTransacao.SAIDA, TipoOrigem.CONTA_BANCARIA)).get(0);
        List<Transacoes> dez = enviar("conta-dez.pdf",
                tx("2026-12-05", "PIX RECEBIDO LOJA MOVEIS EXEMPLO", "700.00", TipoTransacao.ENTRADA, TipoOrigem.CONTA_BANCARIA),
                tx("2026-12-06", "DEVOLUCAO LOJA MOVEIS EXEMPLO", "700.00", TipoTransacao.ENTRADA, TipoOrigem.CONTA_BANCARIA));

        assertThat(dez.get(0).getEstornoDe()).isNull();
        assertThat(dez.get(1).getEstornoDe()).isEqualTo(compra.getId());
    }

    @Test
    void umaCompraSoTemUmReembolso() {
        Transacoes compra = enviar("fatura-dez.pdf",
                fatura("2026-12-10", "LOJA ONLINE EXEMPLO", "27/11/2026", "40.00", TipoTransacao.SAIDA)).get(0);
        List<Transacoes> jan = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO LOJA ONLINE EXEMPLO", "02/12/2026", "40.00", TipoTransacao.ENTRADA),
                fatura("2027-01-10", "ESTORNO LOJA ONLINE EXEMPLO", "03/12/2026", "40.00", TipoTransacao.ENTRADA));

        assertThat(jan).filteredOn(r -> compra.getId().equals(r.getEstornoDe())).hasSize(1);
    }

    @Test
    void apagarAFaturaDaCompraSoltaOReembolso() {
        Transacoes compra = enviar("fatura-dez.pdf",
                fatura("2026-12-10", "LOJA ELETRONICOS EXEMPLO", "27/11/2026", "2000.00", TipoTransacao.SAIDA)).get(0);
        Transacoes reembolso = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "05/12/2026", "2000.00", TipoTransacao.ENTRADA)).get(0);

        service.apagarImportacao(compra.getImportacao());

        assertThat(reembolso.getEstornoDe()).isNull();
        assertThat(queContam()).hasSize(1);
    }

    @Test
    void aCategoriaDaCompraPassaParaOReembolso() {
        com.dashboard.finance_api.entity.Categorias eletronicos = new com.dashboard.finance_api.entity.Categorias();
        eletronicos.setId(7L);
        Transacoes linha = fatura("2026-12-10", "LOJA ELETRONICOS EXEMPLO", "27/11/2026", "2000.00", TipoTransacao.SAIDA);
        linha.setCategoria(eletronicos);
        enviar("fatura-dez.pdf", linha);

        Transacoes reembolso = enviar("fatura-jan.pdf",
                fatura("2027-01-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "05/12/2026", "2000.00", TipoTransacao.ENTRADA)).get(0);

        assertThat(reembolso.getCategoria()).isSameAs(eletronicos);
    }
}
