package com.dashboard.finance_api.service;

import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.dto.RelatorioAnual;
import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.util.Mensagens;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RelatorioAnualTest {

    private static final TipoTransacao SAIDA = TipoTransacao.SAIDA;
    private static final TipoTransacao ENTRADA = TipoTransacao.ENTRADA;
    private static final StatusTransacao OK = StatusTransacao.CONFIRMADA;

    private final Mensagens mensagens = Textos.mensagens();
    private final RelatorioAnualService service = new RelatorioAnualService();
    private final RelatorioAnualPdf pdf = new RelatorioAnualPdf();
    private final RelatorioAnualPlanilha planilha = new RelatorioAnualPlanilha();
    private long proximoId = 1;

    @BeforeEach
    void preparar() {
        ReflectionTestUtils.setField(service, "mensagens", mensagens);
        ReflectionTestUtils.setField(pdf, "mensagens", mensagens);
        ReflectionTestUtils.setField(planilha, "mensagens", mensagens);
        LocaleContextHolder.setLocale(Mensagens.locale(Mensagens.PORTUGUES));
    }

    @AfterEach
    void limpar() {
        LocaleContextHolder.resetLocaleContext();
    }

    private Categorias categoria(long id, String nome) {
        Categorias c = new Categorias();
        ReflectionTestUtils.setField(c, "id", id);
        c.setNomeCategoria(nome);
        return c;
    }

    private Transacoes tx(String data, String descricao, String valor, TipoTransacao tipo, TipoOrigem origem,
                          StatusTransacao status, Categorias categoria) {
        Transacoes t = new Transacoes();
        ReflectionTestUtils.setField(t, "id", proximoId++);
        t.setDataGasto(LocalDate.parse(data));
        t.setDescricao(descricao);
        t.setAmount(new BigDecimal(valor));
        t.setTipoTransacao(tipo);
        t.setTipoOrigem(origem);
        t.setStatus(status);
        t.setCategoria(categoria);
        return t;
    }

    private List<Transacoes> anoDeTeste() {
        Categorias mercado = categoria(1, "Mercado");
        Categorias lazer = categoria(2, "Lazer");
        Categorias casa = categoria(3, "Casa e contas");
        List<Transacoes> lista = new ArrayList<>(List.of(
                tx("2025-01-05", "SALARIO", "5000.00", ENTRADA, TipoOrigem.CONTA_BANCARIA, OK, null),
                tx("2025-01-10", "SUPERMERCADO", "432.18", SAIDA, TipoOrigem.CONTA_BANCARIA, OK, mercado),
                tx("2025-01-12", "PIX PIZZA 🍕", "60.00", SAIDA, TipoOrigem.PIX, OK, lazer),
                tx("2025-02-05", "SALARIO", "5000.00", ENTRADA, TipoOrigem.CONTA_BANCARIA, OK, null),
                tx("2025-02-08", "COMPRA LOJA <&> \"ASPAS\"", "389.90", SAIDA, TipoOrigem.CARTAO_CREDITO, OK, casa),
                tx("2025-02-09", "ESTORNO COMPRA LOJA", "89.90", ENTRADA, TipoOrigem.CARTAO_CREDITO, OK, casa),
                tx("2025-02-15", "PAGAMENTO FATURA CARTAO", "1200.00", SAIDA, TipoOrigem.CONTA_BANCARIA, OK, null),
                tx("2025-02-20", "Padaria", "23.50", SAIDA, TipoOrigem.NOTA_FISCAL, StatusTransacao.PENDENTE, mercado),
                tx("2025-04-10", "BOLETO CONDOMINIO", "780.00", SAIDA, TipoOrigem.BOLETO, OK, casa),
                tx("2025-05-01", "PAGTO CARTÃO DE CRÉDITO", "300.00", SAIDA, TipoOrigem.CONTA_BANCARIA, OK, null),
                tx("2025-12-20", "PIX RECEBIDO", "150.00", ENTRADA, TipoOrigem.PIX, OK, null)));
        return lista;
    }

    private RelatorioAnual montar() {
        return service.montar(anoDeTeste(), 2025, YearMonth.of(2026, 12));
    }

    @Test
    void totaisDoAnoIguaisAosDaTela() {
        RelatorioAnual r = montar();

        assertThat(r.entrou()).isEqualByComparingTo("10150.00");
        assertThat(r.saiu()).isEqualByComparingTo("1872.18");
        assertThat(r.saldo()).isEqualByComparingTo("8277.82");
        assertThat(r.temPendentes()).isTrue();
        assertThat(r.temNaoSomadas()).isTrue();
    }

    @Test
    void mesAMesComEstornoEFaturaRepetida() {
        Map<String, String[]> esperado = new LinkedHashMap<>();
        esperado.put("2025-01", new String[] { "5000.00", "492.18" });
        esperado.put("2025-02", new String[] { "5000.00", "300.00" });
        esperado.put("2025-04", new String[] { "0", "780.00" });
        esperado.put("2025-05", new String[] { "0", "300.00" });
        esperado.put("2025-12", new String[] { "150.00", "0" });

        RelatorioAnual r = montar();
        assertThat(r.meses()).hasSize(12);
        for (RelatorioAnual.Mes mes : r.meses()) {
            String[] valores = esperado.getOrDefault(mes.mes().toString(), new String[] { "0", "0" });
            assertThat(mes.entrou()).as("entrou em %s", mes.mes()).isEqualByComparingTo(valores[0]);
            assertThat(mes.saiu()).as("saiu em %s", mes.mes()).isEqualByComparingTo(valores[1]);
        }
        RelatorioAnual.Mes fevereiro = r.meses().get(1);
        assertThat(fevereiro.linhas()).filteredOn(RelatorioAnual.Linha::faturaRepetida)
                .extracting(l -> l.transacao().getDescricao()).containsExactly("PAGAMENTO FATURA CARTAO");
        assertThat(fevereiro.linhas()).filteredOn(RelatorioAnual.Linha::pendente)
                .extracting(l -> l.transacao().getDescricao()).containsExactly("Padaria");
        assertThat(fevereiro.linhas()).filteredOn(RelatorioAnual.Linha::estorno).hasSize(1);
    }

    @Test
    void gastosPorCategoriaDoMaiorParaOMenor() {
        assertThat(montar().categorias())
                .extracting(RelatorioAnual.Categoria::nome, c -> c.total().toPlainString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Casa e contas", "1080.00"),
                        org.assertj.core.groups.Tuple.tuple("Mercado", "432.18"),
                        org.assertj.core.groups.Tuple.tuple("Sem categoria", "300.00"),
                        org.assertj.core.groups.Tuple.tuple("Lazer", "60.00"));
    }

    @Test
    void ganhosPorCategoriaDoMaiorParaOMenorSemPendenteNemEstorno() throws Exception {
        List<Transacoes> lista = anoDeTeste();
        lista.add(tx("2025-03-05", "FREELA", "800.00", ENTRADA, TipoOrigem.PIX, OK, categoria(4, "Trabalho")));
        lista.add(tx("2025-06-05", "PRESENTE", "200.00", ENTRADA, TipoOrigem.PIX, OK, categoria(5, "Presente")));
        lista.add(tx("2025-06-06", "PIX AINDA PENDENTE", "999.00", ENTRADA, TipoOrigem.PIX, StatusTransacao.PENDENTE, categoria(5, "Presente")));
        RelatorioAnual r = service.montar(lista, 2025, YearMonth.of(2026, 12));

        assertThat(r.ganhos()).extracting(RelatorioAnual.Categoria::nome, c -> c.total().toPlainString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Sem categoria", "10150.00"),
                        org.assertj.core.groups.Tuple.tuple("Trabalho", "800.00"),
                        org.assertj.core.groups.Tuple.tuple("Presente", "200.00"));
        assertThat(r.ganhos().stream().map(RelatorioAnual.Categoria::total).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo(r.entrou());
        try (PDDocument documento = PDDocument.load(pdf.gerar(r, "Fulano"))) {
            assertThat(new PDFTextStripper().getText(documento)).contains("Ganhos por categoria", "Trabalho");
        }
    }

    @Test
    void compraReembolsadaNoAnoSeguinteFicaForaDoRelatorio() {
        List<Transacoes> ano = anoDeTeste();
        Transacoes devolvida = tx("2025-12-10", "LOJA ELETRONICOS EXEMPLO", "2000.00", SAIDA, TipoOrigem.CARTAO_CREDITO, OK, null);
        ano.add(devolvida);

        RelatorioAnual r = service.montar(ano, 2025, YearMonth.of(2026, 12), java.util.Set.of(devolvida.getId()));

        assertThat(r.saiu()).isEqualByComparingTo("1872.18");
        assertThat(r.meses().get(11).linhas()).extracting(l -> l.transacao().getDescricao())
                .doesNotContain("LOJA ELETRONICOS EXEMPLO");
    }

    @Test
    void compraEReembolsoLigadosSaemOsDois() {
        List<Transacoes> ano = anoDeTeste();
        Transacoes compra = tx("2025-06-20", "LOJA ELETRONICOS EXEMPLO", "2000.00", SAIDA, TipoOrigem.CARTAO_CREDITO, OK, null);
        Transacoes reembolso = tx("2025-07-10", "ESTORNO LOJA ELETRONICOS EXEMPLO", "2000.00", ENTRADA, TipoOrigem.CARTAO_CREDITO, OK, null);
        reembolso.setEstornoDe(compra.getId());
        ano.add(compra);
        ano.add(reembolso);

        RelatorioAnual r = service.montar(ano, 2025, YearMonth.of(2026, 12));

        assertThat(r.saiu()).isEqualByComparingTo("1872.18");
        assertThat(r.entrou()).isEqualByComparingTo(service.montar(anoDeTeste(), 2025, YearMonth.of(2026, 12)).entrou());
    }

    @Test
    void notaJaPagaFicaForaDoRelatorio() {
        List<Transacoes> ano = anoDeTeste();
        Transacoes notaPaga = tx("2025-01-10", "Nota do supermercado", "432.18", SAIDA, TipoOrigem.NOTA_FISCAL, OK, null);
        notaPaga.setPagamentoId(ano.get(1).getId());
        ano.add(notaPaga);

        RelatorioAnual r = service.montar(ano, 2025, YearMonth.of(2026, 12));

        assertThat(r.saiu()).isEqualByComparingTo("1872.18");
        assertThat(r.meses().get(0).linhas()).extracting(l -> l.transacao().getDescricao())
                .doesNotContain("Nota do supermercado");
    }

    @Test
    void anoAtualVaiAteOMesDeHojeMasEsticaSeTiverDataMaisAFrente() {
        List<Transacoes> doAno = List.of(tx("2026-03-02", "X", "1.00", SAIDA, TipoOrigem.PIX, OK, null));
        assertThat(service.montar(doAno, 2026, YearMonth.of(2026, 5)).meses()).hasSize(5);

        List<Transacoes> comFutura = List.of(tx("2026-08-02", "X", "1.00", SAIDA, TipoOrigem.PIX, OK, null));
        assertThat(service.montar(comFutura, 2026, YearMonth.of(2026, 5)).meses()).hasSize(8);
    }

    @Test
    void pdfTemOsTotaisAsMarcasEONumeroDasPaginas() throws Exception {
        byte[] arquivo = pdf.gerar(montar(), "Fulano Exemplo");

        try (PDDocument documento = PDDocument.load(arquivo)) {
            String texto = new PDFTextStripper().getText(documento);
            assertThat(documento.getNumberOfPages()).isGreaterThanOrEqualTo(2);
            assertThat(texto).contains("Relatório anual 2025", "Fulano Exemplo", "R$ 10.150,00", "R$ 1.872,18",
                    "[Pendente] Padaria", "[Não somado] PAGAMENTO FATURA", "Estorno",
                    "Página 1 de " + documento.getNumberOfPages());
        }
    }

    @Test
    void pdfMostraADescricaoInteiraQuebrandoALinha() throws Exception {
        String comprida = "PAGAMENTO DE BOLETO ENERGIA ELETRICA COMPANHIA FICTICIA DE DISTRIBUICAO REFERENCIA NOVEMBRO FIMDOTEXTO";
        List<Transacoes> lista = anoDeTeste();
        lista.add(tx("2025-03-03", comprida, "187.45", SAIDA, TipoOrigem.BOLETO, OK, null));
        lista.add(tx("2025-03-04", "CODIGO" + "X".repeat(80) + "FIM", "10.00", SAIDA, TipoOrigem.PIX, OK, null));

        try (PDDocument documento = PDDocument.load(pdf.gerar(service.montar(lista, 2025, YearMonth.of(2026, 12)), "Fulano"))) {
            String texto = new PDFTextStripper().getText(documento).replaceAll("\\s+", " ");
            assertThat(texto).contains("FICTICIA DE", "DISTRIBUICAO", "FIMDOTEXTO", "XFIM");
            assertThat(texto).doesNotContain("ENERGIA ELETRICA COMPANHIA...", "XXX...");
        }
    }

    @Test
    void pdfEmInglesUsaOsTextosEOFormatoDoIngles() throws Exception {
        LocaleContextHolder.setLocale(Mensagens.locale(Mensagens.INGLES));
        try (PDDocument documento = PDDocument.load(pdf.gerar(montar(), "Fulano"))) {
            assertThat(new PDFTextStripper().getText(documento)).contains("Annual report 2025", "R$10,150.00", "[Pending]");
        }
    }

    @Test
    void planilhaEUmXlsxValidoComTodasAsAbas() throws Exception {
        Map<String, String> partes = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(planilha.gerar(montar(), "Fulano")))) {
            ZipEntry entrada;
            while ((entrada = zip.getNextEntry()) != null) {
                partes.put(entrada.getName(), new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        }

        assertThat(partes).containsKeys("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/styles.xml",
                "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml", "xl/worksheets/sheet3.xml", "xl/worksheets/sheet4.xml",
                "xl/worksheets/sheet5.xml");
        var leitor = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (Map.Entry<String, String> parte : partes.entrySet()) {
            assertThatCode(() -> leitor.parse(new ByteArrayInputStream(parte.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                    .as(parte.getKey()).doesNotThrowAnyException();
        }
        assertThat(partes.get("xl/workbook.xml")).contains("name=\"Resumo\"", "name=\"Categorias\"", "name=\"Ganhos\"", "name=\"Transações\"",
                "name=\"Fora do extrato\"");
        assertThat(partes.get("xl/worksheets/sheet1.xml")).contains("<f>SUM(B12:B23)</f>",
                "<hyperlink ref=\"A3\" location=\"'Transações'!A1\"", "<hyperlink ref=\"A4\" location=\"'Categorias'!A1\"",
                "<hyperlink ref=\"A5\" location=\"'Ganhos'!A1\"", "<hyperlink ref=\"A6\" location=\"'Fora do extrato'!A1\"");
        assertThat(partes.get("xl/worksheets/sheet3.xml")).contains("Sem categoria", "<f>SUM(B2:B2)</f>");
        String transacoes = partes.get("xl/worksheets/sheet4.xml");
        assertThat(transacoes).contains("COMPRA LOJA &lt;&amp;&gt; &quot;ASPAS&quot;", "<autoFilter ref=\"A1:H12\"/>", "Pendente", "Não somado");
    }

    private Transacoes comOrigem(Transacoes t, String tipoImportacao) {
        if (tipoImportacao != null) t.setImportacao(new com.dashboard.finance_api.entity.Importacao(null, "arquivo", tipoImportacao));
        return t;
    }

    private List<Transacoes> mesComForaDoExtrato() {
        Transacoes ligado = tx("2025-03-09", "PIX A MAO JA NO EXTRATO", "45.00", SAIDA, TipoOrigem.PIX, OK, null);
        ligado.setPagamentoId(999L);
        return new ArrayList<>(List.of(
                comOrigem(tx("2025-03-05", "SALARIO", "3000.00", ENTRADA, TipoOrigem.CONTA_BANCARIA, OK, null), "EXTRATO_PDF"),
                comOrigem(tx("2025-03-06", "MERCADO", "120.00", SAIDA, TipoOrigem.CONTA_BANCARIA, OK, null), "EXTRATO_PDF"),
                comOrigem(tx("2025-03-10", "LOJA CARTAO", "80.00", SAIDA, TipoOrigem.CARTAO_CREDITO, OK, null), "EXTRATO_PDF"),
                tx("2025-03-07", "FEIRA", "35.00", SAIDA, TipoOrigem.DINHEIRO, OK, null),
                tx("2025-03-08", "PIX AMIGO", "50.00", SAIDA, TipoOrigem.PIX, OK, null),
                tx("2025-03-11", "DINHEIRO RECEBIDO", "20.00", ENTRADA, TipoOrigem.DINHEIRO, OK, null),
                comOrigem(tx("2025-03-12", "PLANO DE SAUDE", "210.50", SAIDA, TipoOrigem.BOLETO, OK, null), "COMPROVANTE"),
                comOrigem(tx("2025-03-13", "PADARIA NOTA", "18.90", SAIDA, TipoOrigem.NOTA_FISCAL, OK, null), "NOTA_FISCAL"),
                ligado,
                tx("2025-03-14", "AINDA PENDENTE", "99.00", SAIDA, TipoOrigem.PIX, StatusTransacao.PENDENTE, null)));
    }

    @Test
    void foraDoExtratoTemSoOQueOBancoNaoMostra() {
        RelatorioAnual r = service.montarMes(mesComForaDoExtrato(), YearMonth.of(2025, 3));

        assertThat(r.foraDoExtrato()).extracting(l -> l.transacao().getDescricao())
                .containsExactly("FEIRA", "PIX AMIGO", "DINHEIRO RECEBIDO", "PLANO DE SAUDE", "PADARIA NOTA");
        assertThat(r.foraDoExtratoSaiu()).isEqualByComparingTo("314.40");
        assertThat(r.foraDoExtratoEntrou()).isEqualByComparingTo("20.00");
    }

    @Test
    void relatorioMensalTemSoOMesComAsMesmasRegrasDoAnual() {
        RelatorioAnual anual = montar();
        RelatorioAnual fevereiro = service.montarMes(anoDeTeste(), YearMonth.of(2025, 2));

        assertThat(fevereiro.mensal()).isTrue();
        assertThat(fevereiro.meses()).hasSize(1);
        RelatorioAnual.Mes doAnual = anual.meses().get(1);
        assertThat(fevereiro.entrou()).isEqualByComparingTo(doAnual.entrou());
        assertThat(fevereiro.saiu()).isEqualByComparingTo(doAnual.saiu());
        assertThat(fevereiro.temPendentes()).isTrue();
        assertThat(fevereiro.temNaoSomadas()).isTrue();
        assertThat(anual.mensal()).isFalse();
    }

    @Test
    void mesSemTransacoesDaErroComOMes() {
        assertThatCode(() -> service.montarMes(anoDeTeste(), YearMonth.of(2025, 3)))
                .isInstanceOf(com.dashboard.finance_api.util.ErroNegocio.class);
    }

    @Test
    void pdfMensalTemTituloDoMesEForaDoExtratoSemMesAMes() throws Exception {
        try (PDDocument documento = PDDocument.load(pdf.gerar(service.montarMes(mesComForaDoExtrato(), YearMonth.of(2025, 3)), "Fulano"))) {
            String texto = new PDFTextStripper().getText(documento);
            assertThat(texto).contains("Relatório de março de 2025", "01/03/2025 a 31/03/2025", "Fora do extrato",
                    "Dinheiro", "Pix (à mão)", "Comprovante", "Nota fiscal", "Total das saídas", "-R$ 314,40",
                    "Total das entradas", "+R$ 20,00", "Transações do mês");
            assertThat(texto).doesNotContain("Mês a mês", "PIX A MAO JA NO EXTRATO");
        }
    }

    @Test
    void pdfAnualTambemTemForaDoExtrato() throws Exception {
        try (PDDocument documento = PDDocument.load(pdf.gerar(montar(), "Fulano"))) {
            assertThat(new PDFTextStripper().getText(documento)).contains("Mês a mês", "Fora do extrato");
        }
    }

    @Test
    void planilhaMensalEValidaComAAbaForaDoExtrato() throws Exception {
        Map<String, String> partes = new LinkedHashMap<>();
        byte[] arquivo = planilha.gerar(service.montarMes(mesComForaDoExtrato(), YearMonth.of(2025, 3)), "Fulano");
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(arquivo))) {
            ZipEntry entrada;
            while ((entrada = zip.getNextEntry()) != null) {
                partes.put(entrada.getName(), new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        var leitor = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (Map.Entry<String, String> parte : partes.entrySet()) {
            assertThatCode(() -> leitor.parse(new ByteArrayInputStream(parte.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                    .as(parte.getKey()).doesNotThrowAnyException();
        }
        String resumo = partes.get("xl/worksheets/sheet1.xml");
        assertThat(resumo).contains("Relatório de março de 2025").doesNotContain("Mês a mês");
        assertThat(partes.get("xl/worksheets/sheet5.xml")).contains("FEIRA", "Pix (à mão)", "Comprovante",
                "<f>SUM(F5:F9)</f><v>-294.40</v>");
    }
}
