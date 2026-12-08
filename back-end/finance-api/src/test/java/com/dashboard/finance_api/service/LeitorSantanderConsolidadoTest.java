package com.dashboard.finance_api.service;

import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.util.ErroNegocio;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeitorSantanderConsolidadoTest {

    private static final List<String> PAGINA_1 = List.of(
            "EXTRATO CONSOLIDADO",
            "junho/2026",
            "Prezado cliente,",
            "Sua segurança é importante para nós!");

    private static final List<String> PAGINA_2 = List.of(
            "Resumo - junho/2026",
            "Nome",
            "CLIENTE FICTICIO",
            "(=) Saldo de Conta Corrente  em 31/05 100,00",
            "(=) Saldo de Conta Corrente em 30/06 20,01",
            "Conta Corrente",
            "Movimentação",
            "Data Descrição Nº Documento Movimento (R$) Saldo (R$)",
            "SALDO EM 31/05 100,00",
            "05/06  PIX RECEBIDO FULANO DE TAL 123456 1.000,00",
            " PIX ENVIADO - 300,00-",
            "Clinica Exemplo Ltda",
            " PAGAMENTO DE BOLETO OUTROS BANCOS - 120,00- 680,00",
            "LOJA ESPORTE EXEMPLO",
            "10/06  RESG POUP - CENTRAL/INTERNET/APP 222222 50,00",
            "DE: 0000.60.000000-0",
            " PIX RECEBIDO - 0,01",
            "Ciclano da Silva",
            " PIX ENVIADO Ciclano da Silva - 200,00- 530,01",
            " TRANSFERENCIA PARA CONTA POUPANCA 333333 500,00- 30,01",
            "PARA: 0000.60.000000-0",
            "Extrato_PF_A4_Basico - 01/01/2024",
            "BALP_XX_EXEMPLO.PIM -",
            "Pagina:  2/4");

    private static final List<String> PAGINA_3 = List.of(
            "EXTRATO CONSOLIDADO",
            "junho/2026",
            "Data Descrição Nº Documento Movimento (R$) Saldo (R$)",
            "SALDO EM 10/06 30,01",
            "20/06  PIX ENVIADO Loja Marketplace - 10,00- 20,01",
            "SALDO EM 30/06 20,01",
            "Se você não tem Limite da Conta e a sua conta ficou com saldo devedor...",
            "Saldos por Período",
            "05 680,00 0,00 0,00 0,00 0,00 0,00 680,00");

    private static final List<String> PAGINA_4 = List.of(
            "Produtos Não Vinculados à Conta Corrente",
            "Poupança",
            "Agência Conta Poupança",
            "0000 60.000000-0",
            "Movimentação",
            "Data Descrição Movimento (R$) Saldo (R$)",
            "31/05 SALDO ANTERIOR 1.000,00",
            "10/06 RESG POUP - CENTRAL/INTERNET/APP 50,00-",
            "PARA: 0000.02.000000-0",
            "REMUNERACAO BASICA TAXA = 0,1700 % 1,00",
            "JUROS TAXA = 0,50 % 2,50 953,50",
            "15/06 TRANSFERENCIA PROGRAMADA 200,00",
            "DE: 0000.92.000000-0",
            "TRANSFERENCIA DE CONTA CORRENTE 500,00 1.653,50",
            "DE: 0000.02.000000-0",
            "30/06 SALDO ATUAL 1.653,50",
            "Resumo",
            "TOTAL 1.000,00 - - 703,50 50,00- 1.653,50");

    private static String texto(List<List<String>> paginas) {
        List<String> tudo = new ArrayList<>();
        paginas.forEach(tudo::addAll);
        return String.join("\n", tudo);
    }

    private static final String EXTRATO = texto(List.of(PAGINA_1, PAGINA_2, PAGINA_3, PAGINA_4));

    private List<Transacoes> ler(String texto) {
        return LeitorSantanderConsolidado.ler(texto, YearMonth.of(2026, 6), new Usuario());
    }

    private static BigDecimal soma(List<Transacoes> lista, TipoTransacao tipo) {
        return lista.stream().filter(t -> t.getTipoTransacao() == tipo).map(Transacoes::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void reconheceSoOConsolidadoDoSantander() {
        assertThat(LeitorSantanderConsolidado.reconhece(EXTRATO)).isTrue();
        assertThat(LeitorSantanderConsolidado.reconhece("Extrato de conta corrente\nSaldo em 01/06 10,00")).isFalse();
    }

    @Test
    void totaisBatemComOQueFicouGuardado() {
        List<Transacoes> lidas = ler(EXTRATO);

        assertThat(soma(lidas, TipoTransacao.ENTRADA)).isEqualByComparingTo("1203.51");
        assertThat(soma(lidas, TipoTransacao.SAIDA)).isEqualByComparingTo("630.00");
    }

    @Test
    void pegaOsNomesDaLinhaDeBaixoEDescartaAsContas() {
        assertThat(ler(EXTRATO)).extracting(Transacoes::getDescricao).contains(
                "PIX ENVIADO Clinica Exemplo Ltda",
                "PAGAMENTO DE BOLETO OUTROS BANCOS LOJA ESPORTE EXEMPLO",
                "PIX RECEBIDO Ciclano da Silva",
                "PIX ENVIADO Loja Marketplace")
                .noneMatch(d -> d.contains("0000.") || d.contains("Extrato_PF") || d.contains("Pagina"));
    }

    @Test
    void naoPerdeMovimentosDoMesmoDiaNemDepoisDaQuebraDePagina() {
        List<Transacoes> lidas = ler(EXTRATO);

        assertThat(lidas).filteredOn(t -> t.getDataGasto().equals(LocalDate.of(2026, 6, 10))
                && !t.getDescricao().startsWith("POUPANÇA")).hasSize(2);
        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDataGasto()).isEqualTo(LocalDate.of(2026, 6, 20));
            assertThat(t.getAmount()).isEqualByComparingTo("10.00");
        });
    }

    @Test
    void pixParaSiMesmoContaMasOVaiEVoltaComAPoupancaNao() {
        List<Transacoes> lidas = ler(EXTRATO);

        assertThat(lidas).extracting(Transacoes::getDescricao).contains("PIX ENVIADO Ciclano da Silva")
                .noneMatch(d -> d.contains("RESG POUP") || d.contains("TRANSFERENCIA PARA CONTA POUPANCA")
                        || d.contains("TRANSFERENCIA DE CONTA CORRENTE"));
    }

    @Test
    void poupancaTrazATransferenciaDeForaEORendimentoSomadoPorDia() {
        List<Transacoes> daPoupanca = ler(EXTRATO).stream().filter(t -> t.getDescricao().startsWith("POUPANÇA")).toList();

        assertThat(daPoupanca).extracting(Transacoes::getDescricao, t -> t.getAmount().toPlainString())
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("POUPANÇA - TRANSFERENCIA PROGRAMADA", "200.00"),
                        org.assertj.core.groups.Tuple.tuple("POUPANÇA - RENDIMENTO (JUROS + REMUNERAÇÃO)", "3.50"));
        assertThat(daPoupanca).allMatch(t -> t.getTipoTransacao() == TipoTransacao.ENTRADA);
    }

    @Test
    void resgateComOutroNomeEOQueVoltaParaAPoupancaFicamForaSoACompraConta() {
        String extrato = EXTRATO
                .replace("SALDO EM 30/06 20,01", String.join("\n",
                        "22/06  RESGATE POUPANCA AUTOMATICO 444444 500,00",
                        " COMPRA CARTAO DEBITO LOJA FICTICIA - 230,00-",
                        " APLICACAO POUPANCA 555555 270,00- 20,01",
                        "SALDO EM 30/06 20,01"))
                .replace("30/06 SALDO ATUAL 1.653,50", String.join("\n",
                        "22/06 RESGATE AUTOMATICO 500,00-",
                        "APLICACAO DE CONTA 270,00 1.423,50",
                        "30/06 SALDO ATUAL 1.423,50"));

        List<Transacoes> lidas = ler(extrato);

        assertThat(lidas).extracting(Transacoes::getDescricao).contains("COMPRA CARTAO DEBITO LOJA FICTICIA")
                .noneMatch(d -> d.contains("RESGATE") || d.contains("APLICACAO"));
        assertThat(soma(lidas, TipoTransacao.ENTRADA)).isEqualByComparingTo("1203.51");
        assertThat(soma(lidas, TipoTransacao.SAIDA)).isEqualByComparingTo("860.00");
    }

    @Test
    void origemEDirecaoPeloTextoESinal() {
        List<Transacoes> lidas = ler(EXTRATO);

        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDescricao()).startsWith("PAGAMENTO DE BOLETO");
            assertThat(t.getTipoOrigem()).isEqualTo(TipoOrigem.BOLETO);
            assertThat(t.getTipoTransacao()).isEqualTo(TipoTransacao.SAIDA);
        });
        assertThat(lidas).anySatisfy(t -> {
            assertThat(t.getDescricao()).isEqualTo("PIX RECEBIDO FULANO DE TAL");
            assertThat(t.getTipoOrigem()).isEqualTo(TipoOrigem.PIX);
            assertThat(t.getTipoTransacao()).isEqualTo(TipoTransacao.ENTRADA);
        });
    }

    @Test
    void saldoQueNaoBateRecusaOArquivo() {
        String errado = EXTRATO.replace("(=) Saldo de Conta Corrente em 30/06 20,01", "(=) Saldo de Conta Corrente em 30/06 25,01");
        assertThatThrownBy(() -> ler(errado)).isInstanceOf(ErroNegocio.class)
                .satisfies(e -> assertThat(((ErroNegocio) e).getChave()).isEqualTo("erro.extrato.saldo.nao.bate"));

        String poupancaErrada = EXTRATO.replace("30/06 SALDO ATUAL 1.653,50", "30/06 SALDO ATUAL 1.600,00");
        assertThatThrownBy(() -> ler(poupancaErrada)).isInstanceOf(ErroNegocio.class);
    }

    @Test
    void extratoSemPoupancaLeSoAConta() {
        List<Transacoes> lidas = ler(texto(List.of(PAGINA_1, PAGINA_2, PAGINA_3)));

        assertThat(lidas).noneMatch(t -> t.getDescricao().startsWith("POUPANÇA"));
        assertThat(soma(lidas, TipoTransacao.ENTRADA)).isEqualByComparingTo("1000.01");
    }

    @Test
    void uploadDoPdfUsaEsteLeitor() throws Exception {
        ProcessamentoService processamento = new ProcessamentoService();
        ReflectionTestUtils.setField(processamento, "mensagens", Textos.mensagens());
        byte[] pdf = pdf(List.of(PAGINA_1, PAGINA_2, PAGINA_3, PAGINA_4));

        List<Transacoes> lidas = processamento.processarExtratoPdf(
                new MockMultipartFile("file", "extrato.pdf", "application/pdf", pdf), new Usuario(), TipoOrigem.CONTA_BANCARIA);

        assertThat(lidas).hasSize(8);
        assertThat(soma(lidas, TipoTransacao.ENTRADA)).isEqualByComparingTo("1203.51");
        assertThat(soma(lidas, TipoTransacao.SAIDA)).isEqualByComparingTo("630.00");
    }

    private static byte[] pdf(List<List<String>> paginas) throws Exception {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            for (List<String> linhas : paginas) {
                PDPage pagina = new PDPage();
                documento.addPage(pagina);
                try (PDPageContentStream conteudo = new PDPageContentStream(documento, pagina)) {
                    float y = 750;
                    for (String linha : linhas) {
                        conteudo.beginText();
                        conteudo.setFont(PDType1Font.HELVETICA, 9);
                        conteudo.newLineAtOffset(40, y);
                        conteudo.showText(linha.replace("…", "..."));
                        conteudo.endText();
                        y -= 14;
                    }
                }
            }
            documento.save(saida);
            return saida.toByteArray();
        }
    }
}
