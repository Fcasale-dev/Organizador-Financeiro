package com.dashboard.finance_api.service;

import com.dashboard.finance_api.dto.RelatorioAnual;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.util.Mensagens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Component
public class RelatorioAnualPlanilha {

    private static final int TITULO = 1;
    private static final int APAGADO = 2;
    private static final int CABECALHO = 3;
    private static final int MOEDA = 4;
    private static final int MOEDA_TOTAL = 5;
    private static final int DATA = 6;
    private static final int TEXTO_TOTAL = 7;
    private static final int PERCENTUAL = 8;
    private static final int MOEDA_COM_SINAL = 9;
    private static final int MOEDA_APAGADA = 10;
    private static final int DATA_APAGADA = 11;
    private static final int MOEDA_DESTAQUE = 12;
    private static final int NOTA = 13;
    private static final int SALDO_TOTAL = 14;
    private static final int PERCENTUAL_TOTAL = 15;
    private static final int MOEDA_POSITIVA = 16;
    private static final int MOEDA_NEGATIVA = 17;
    private static final int SALDO_TOTAL_POSITIVO = 18;
    private static final int SALDO_TOTAL_NEGATIVO = 19;
    private static final int CABECALHO_DIREITA = 20;
    private static final int DESTAQUE_POSITIVO = 21;
    private static final int DESTAQUE_NEGATIVO = 22;
    private static final int LINK = 23;

    @Autowired
    private Mensagens mensagens;

    public byte[] gerar(RelatorioAnual relatorio, String nomeUsuario) throws IOException {
        Locale locale = "en".equals(LocaleContextHolder.getLocale().getLanguage())
                ? Locale.forLanguageTag("en-GB") : Locale.forLanguageTag(Mensagens.PORTUGUES);
        List<Aba> abas = List.of(
                abaResumo(relatorio, nomeUsuario, locale),
                abaCategorias(mensagens.get("planilha.aba.categorias"), relatorio.categorias(), relatorio.saiu(), "relatorio.sem.gastos"),
                abaCategorias(mensagens.get("planilha.aba.ganhos"), relatorio.ganhos(), relatorio.entrou(), "relatorio.sem.ganhos"),
                abaTransacoes(relatorio, locale),
                abaForaDoExtrato(relatorio));

        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(saida, StandardCharsets.UTF_8)) {
            arquivo(zip, "[Content_Types].xml", tiposDeConteudo(abas.size()));
            arquivo(zip, "_rels/.rels", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    </Relationships>""");
            arquivo(zip, "xl/workbook.xml", pastaDeTrabalho(abas));
            arquivo(zip, "xl/_rels/workbook.xml.rels", relacoesDaPasta(abas.size()));
            arquivo(zip, "xl/styles.xml", estilos());
            for (int i = 0; i < abas.size(); i++) {
                arquivo(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", abas.get(i).xml());
            }
        }
        return saida.toByteArray();
    }

    private Aba abaResumo(RelatorioAnual relatorio, String nomeUsuario, Locale locale) {
        Aba aba = new Aba(mensagens.get("planilha.aba.resumo"), 22, 18, 18, 18);
        String titulo = relatorio.mensal()
                ? mensagens.get("relatorio.titulo.mensal", mesPorExtenso(relatorio.mesUnico(), locale))
                : mensagens.get("relatorio.titulo", String.valueOf(relatorio.ano()));
        aba.linha().texto(titulo, TITULO);
        String gerado = mensagens.get("relatorio.gerado.em", LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        aba.linha().texto(nomeUsuario == null || nomeUsuario.isBlank() ? gerado : nomeUsuario + "  ·  " + gerado, APAGADO);
        aba.link(mensagens.get("planilha.link.transacoes"), mensagens.get("planilha.aba.transacoes"));
        aba.link(mensagens.get("planilha.link.categorias"), mensagens.get("planilha.aba.categorias"));
        aba.link(mensagens.get("planilha.link.ganhos"), mensagens.get("planilha.aba.ganhos"));
        aba.link(mensagens.get("planilha.link.fora"), mensagens.get("planilha.aba.fora"));
        aba.linhaVazia();

        aba.linha().texto(mensagens.get("relatorio.entrou"), APAGADO).texto(mensagens.get("relatorio.saiu"), APAGADO)
                .texto(mensagens.get("relatorio.saldo"), APAGADO);
        aba.linha().numero(relatorio.entrou(), MOEDA_DESTAQUE).numero(relatorio.saiu(), MOEDA_DESTAQUE)
                .numero(relatorio.saldo(), pelaCor(relatorio.saldo(), MOEDA_DESTAQUE, DESTAQUE_POSITIVO, DESTAQUE_NEGATIVO));
        aba.linhaVazia();

        if (!relatorio.mensal()) {
            int linhaCabecalho = aba.linha()
                    .texto(mensagens.get("relatorio.col.mes"), CABECALHO).texto(mensagens.get("relatorio.entrou"), CABECALHO_DIREITA)
                    .texto(mensagens.get("relatorio.saiu"), CABECALHO_DIREITA).texto(mensagens.get("relatorio.saldo"), CABECALHO_DIREITA).numero;
            for (RelatorioAnual.Mes mes : relatorio.meses()) {
                Linha l = aba.linha();
                l.texto(nomeMes(mes.mes(), locale), 0).numero(mes.entrou(), MOEDA).numero(mes.saiu(), MOEDA)
                        .formula("B" + l.numero + "-C" + l.numero, mes.saldo(), pelaCor(mes.saldo(), MOEDA_COM_SINAL, MOEDA_POSITIVA, MOEDA_NEGATIVA));
            }
            int primeira = linhaCabecalho + 1;
            int ultima = linhaCabecalho + relatorio.meses().size();
            aba.linha().texto(mensagens.get("relatorio.total"), TEXTO_TOTAL)
                    .formula("SUM(B" + primeira + ":B" + ultima + ")", relatorio.entrou(), MOEDA_TOTAL)
                    .formula("SUM(C" + primeira + ":C" + ultima + ")", relatorio.saiu(), MOEDA_TOTAL)
                    .formula("SUM(D" + primeira + ":D" + ultima + ")", relatorio.saldo(),
                            pelaCor(relatorio.saldo(), SALDO_TOTAL, SALDO_TOTAL_POSITIVO, SALDO_TOTAL_NEGATIVO));
            aba.linhaVazia();
        }

        secaoCategorias(aba, mensagens.get("relatorio.categorias"), relatorio.categorias(), relatorio.saiu(),
                relatorio.mensal() ? "relatorio.sem.gastos.mes" : "relatorio.sem.gastos");
        secaoCategorias(aba, mensagens.get("relatorio.ganhos"), relatorio.ganhos(), relatorio.entrou(),
                relatorio.mensal() ? "relatorio.sem.ganhos.mes" : "relatorio.sem.ganhos");

        aba.linha().texto(mensagens.get("relatorio.nota.estorno"), NOTA);
        if (relatorio.temPendentes()) aba.linha().texto(mensagens.get("relatorio.nota.pendente"), NOTA);
        if (relatorio.temNaoSomadas()) aba.linha().texto(mensagens.get("relatorio.nota.fatura"), NOTA);
        return aba;
    }

    private void secaoCategorias(Aba aba, String titulo, List<RelatorioAnual.Categoria> lista, BigDecimal total, String chaveVazio) {
        aba.linha().texto(titulo, TEXTO_TOTAL);
        int cabecalho = aba.linha().texto(mensagens.get("relatorio.col.categoria"), CABECALHO)
                .texto(mensagens.get("relatorio.col.total"), CABECALHO_DIREITA)
                .texto(mensagens.get("relatorio.col.percentual"), CABECALHO_DIREITA).numero;
        if (lista.isEmpty()) {
            aba.linha().texto(mensagens.get(chaveVazio), APAGADO);
        } else {
            linhasDeCategorias(aba, lista, total, cabecalho + 1);
        }
        aba.linhaVazia();
    }

    private Aba abaCategorias(String nome, List<RelatorioAnual.Categoria> lista, BigDecimal total, String chaveVazio) {
        Aba aba = new Aba(nome, 32, 18, 16);
        aba.congelarPrimeiraLinha = true;
        aba.linha().texto(mensagens.get("relatorio.col.categoria"), CABECALHO).texto(mensagens.get("relatorio.col.total"), CABECALHO_DIREITA)
                .texto(mensagens.get("relatorio.col.percentual"), CABECALHO_DIREITA);
        if (lista.isEmpty()) {
            aba.linha().texto(mensagens.get(chaveVazio), APAGADO);
            return aba;
        }
        linhasDeCategorias(aba, lista, total, 2);
        return aba;
    }

    // Uma linha por categoria (valor e % sobre a linha de total, por fórmula) e a linha de total no fim.
    private void linhasDeCategorias(Aba aba, List<RelatorioAnual.Categoria> lista, BigDecimal total, int primeira) {
        int linhaTotal = primeira + lista.size();
        for (RelatorioAnual.Categoria categoria : lista) {
            Linha l = aba.linha();
            BigDecimal fracao = total.signum() > 0
                    ? categoria.total().divide(total, 6, java.math.RoundingMode.HALF_UP) : BigDecimal.ZERO;
            l.texto(categoria.nome(), 0).numero(categoria.total(), MOEDA)
                    .formula("IF($B$" + linhaTotal + "=0,0,B" + l.numero + "/$B$" + linhaTotal + ")", fracao, PERCENTUAL);
        }
        aba.linha().texto(mensagens.get("relatorio.total"), TEXTO_TOTAL)
                .formula("SUM(B" + primeira + ":B" + (linhaTotal - 1) + ")",
                        lista.stream().map(RelatorioAnual.Categoria::total).reduce(BigDecimal.ZERO, BigDecimal::add), MOEDA_TOTAL)
                .formula("SUM(C" + primeira + ":C" + (linhaTotal - 1) + ")", BigDecimal.ONE, PERCENTUAL_TOTAL);
    }

    private Aba abaTransacoes(RelatorioAnual relatorio, Locale locale) {
        Aba aba = new Aba(mensagens.get("planilha.aba.transacoes"), 12, 13, 46, 20, 13, 11, 14, 15);
        aba.congelarPrimeiraLinha = true;
        aba.linha().texto(mensagens.get("relatorio.col.data"), CABECALHO).texto(mensagens.get("relatorio.col.mes"), CABECALHO)
                .texto(mensagens.get("relatorio.col.descricao"), CABECALHO).texto(mensagens.get("relatorio.col.categoria"), CABECALHO)
                .texto(mensagens.get("relatorio.col.origem"), CABECALHO).texto(mensagens.get("relatorio.col.tipo"), CABECALHO)
                .texto(mensagens.get("planilha.col.situacao"), CABECALHO).texto(mensagens.get("relatorio.col.valor"), CABECALHO_DIREITA);
        for (RelatorioAnual.Mes mes : relatorio.meses()) {
            for (RelatorioAnual.Linha linha : mes.linhas()) {
                Transacoes t = linha.transacao();
                boolean entrada = t.getTipoTransacao() == TipoTransacao.ENTRADA;
                int estiloTexto = linha.somada() ? 0 : APAGADO;
                String situacao = mensagens.get(linha.pendente() ? "relatorio.marca.pendente"
                        : linha.faturaRepetida() ? "relatorio.marca.nao.somado" : "planilha.situacao.somada");
                String tipo = linha.estorno() ? mensagens.get("relatorio.tipo.estorno")
                        : mensagens.get(entrada ? "relatorio.tipo.entrada" : "relatorio.tipo.saida");
                String categoria = t.getCategoria() != null ? t.getCategoria().getNomeCategoria() : mensagens.get("relatorio.sem.categoria");
                String origem = t.getTipoOrigem() == null ? "-"
                        : mensagens.get("relatorio.origem." + t.getTipoOrigem().name().toLowerCase(Locale.ROOT));
                aba.linha().data(t.getDataGasto(), linha.somada() ? DATA : DATA_APAGADA)
                        .texto(nomeMes(mes.mes(), locale), estiloTexto).texto(t.getDescricao(), estiloTexto)
                        .texto(categoria, estiloTexto).texto(origem, estiloTexto).texto(tipo, estiloTexto)
                        .texto(situacao, estiloTexto)
                        .numero(entrada ? t.getAmount() : t.getAmount().negate(),
                                linha.somada() ? (entrada ? MOEDA_POSITIVA : MOEDA_NEGATIVA) : MOEDA_APAGADA);
            }
        }
        aba.filtro = "A1:H" + aba.linhas.size();
        return aba;
    }

    private Aba abaForaDoExtrato(RelatorioAnual relatorio) {
        Aba aba = new Aba(mensagens.get("planilha.aba.fora"), 12, 46, 20, 18, 11, 15);
        aba.linha().texto(mensagens.get("relatorio.fora.titulo"), TITULO);
        if (relatorio.foraDoExtrato().isEmpty()) {
            aba.linha().texto(mensagens.get("relatorio.fora.vazio"), APAGADO);
            return aba;
        }
        aba.linha().texto(mensagens.get("relatorio.fora.explicacao"), NOTA);
        aba.linhaVazia();
        int cabecalho = aba.linha().texto(mensagens.get("relatorio.col.data"), CABECALHO)
                .texto(mensagens.get("relatorio.col.descricao"), CABECALHO).texto(mensagens.get("relatorio.col.categoria"), CABECALHO)
                .texto(mensagens.get("relatorio.col.origem"), CABECALHO).texto(mensagens.get("relatorio.col.tipo"), CABECALHO)
                .texto(mensagens.get("relatorio.col.valor"), CABECALHO_DIREITA).numero;
        BigDecimal soma = BigDecimal.ZERO;
        for (RelatorioAnual.Linha linha : relatorio.foraDoExtrato()) {
            Transacoes t = linha.transacao();
            boolean entrada = t.getTipoTransacao() == TipoTransacao.ENTRADA;
            BigDecimal valor = entrada ? t.getAmount() : t.getAmount().negate();
            soma = soma.add(valor);
            String categoria = t.getCategoria() != null ? t.getCategoria().getNomeCategoria() : mensagens.get("relatorio.sem.categoria");
            aba.linha().data(t.getDataGasto(), DATA).texto(t.getDescricao(), 0).texto(categoria, 0)
                    .texto(origemForaDoExtrato(t), 0)
                    .texto(mensagens.get(entrada ? "relatorio.tipo.entrada" : "relatorio.tipo.saida"), 0)
                    .numero(valor, entrada ? MOEDA_POSITIVA : MOEDA_NEGATIVA);
        }
        int ultima = cabecalho + relatorio.foraDoExtrato().size();
        aba.linha().texto(mensagens.get("relatorio.total"), TEXTO_TOTAL).texto("", TEXTO_TOTAL).texto("", TEXTO_TOTAL)
                .texto("", TEXTO_TOTAL).texto("", TEXTO_TOTAL)
                .formula("SUM(F" + (cabecalho + 1) + ":F" + ultima + ")", soma,
                        pelaCor(soma, SALDO_TOTAL, SALDO_TOTAL_POSITIVO, SALDO_TOTAL_NEGATIVO));
        return aba;
    }

    private String origemForaDoExtrato(Transacoes t) {
        String origem = t.getTipoOrigem() == null ? "-"
                : mensagens.get("relatorio.origem." + t.getTipoOrigem().name().toLowerCase(Locale.ROOT));
        if (t.getImportacao() != null) {
            return "COMPROVANTE".equals(t.getImportacao().getTipo()) ? mensagens.get("relatorio.fora.comprovante") : origem;
        }
        if (t.getTipoOrigem() == com.dashboard.finance_api.enums.TipoOrigem.DINHEIRO) return origem;
        return mensagens.get("relatorio.fora.manual", origem);
    }

    // Cor pelo sinal e não por formato [Color10]: no LibreOffice as cores de formato saem diferentes.
    private static int pelaCor(BigDecimal valor, int neutro, int positivo, int negativo) {
        return valor.signum() > 0 ? positivo : valor.signum() < 0 ? negativo : neutro;
    }

    private static String nomeMes(YearMonth mes, Locale locale) {
        String nome = mes.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale);
        return Character.toUpperCase(nome.charAt(0)) + nome.substring(1);
    }

    private static String mesPorExtenso(YearMonth mes, Locale locale) {
        if (locale.getLanguage().equals("en")) return nomeMes(mes, locale) + " " + mes.getYear();
        return mes.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale) + " de " + mes.getYear();
    }

    private static final class Aba {
        final String nome;
        final double[] larguras;
        final List<Linha> linhas = new ArrayList<>();
        boolean congelarPrimeiraLinha;
        String filtro;
        final List<String[]> links = new ArrayList<>();

        Aba(String nome, double... larguras) {
            this.nome = nome;
            this.larguras = larguras;
        }

        Linha linha() {
            Linha l = new Linha(linhas.size() + 1);
            linhas.add(l);
            return l;
        }

        void linhaVazia() {
            linha();
        }

        void link(String texto, String aba) {
            Linha l = linha();
            l.texto(texto, LINK);
            links.add(new String[] { "A" + l.numero, aba, texto });
        }

        String xml() {
            StringBuilder sb = new StringBuilder("""
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                    <sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>
                    <sheetViews><sheetView workbookViewId="0">""");
            if (congelarPrimeiraLinha) {
                sb.append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>");
            }
            sb.append("</sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"18\" customHeight=\"1\"/><cols>");
            for (int i = 0; i < larguras.length; i++) {
                sb.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                        .append("\" width=\"").append(larguras[i]).append("\" customWidth=\"1\"/>");
            }
            sb.append("</cols><sheetData>");
            for (Linha l : linhas) {
                sb.append("<row r=\"").append(l.numero).append("\">").append(l.celulas).append("</row>");
            }
            sb.append("</sheetData>");
            if (filtro != null) sb.append("<autoFilter ref=\"").append(filtro).append("\"/>");
            if (!links.isEmpty()) {
                sb.append("<hyperlinks>");
                for (String[] link : links) {
                    String destino = "'" + link[1].replace("'", "''") + "'!A1";
                    sb.append("<hyperlink ref=\"").append(link[0]).append("\" location=\"").append(escapar(destino))
                            .append("\" display=\"").append(escapar(link[2])).append("\"/>");
                }
                sb.append("</hyperlinks>");
            }
            sb.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.6\" bottom=\"0.6\" header=\"0.3\" footer=\"0.3\"/>")
                    .append("<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>");
            sb.append("</worksheet>");
            return sb.toString();
        }
    }

    private static final class Linha {
        final int numero;
        final StringBuilder celulas = new StringBuilder();
        int coluna;

        Linha(int numero) {
            this.numero = numero;
        }

        private String proximaReferencia() {
            return (char) ('A' + coluna++) + String.valueOf(numero);
        }

        Linha texto(String valor, int estilo) {
            celulas.append("<c r=\"").append(proximaReferencia()).append("\" t=\"inlineStr\" s=\"").append(estilo)
                    .append("\"><is><t xml:space=\"preserve\">").append(escapar(valor)).append("</t></is></c>");
            return this;
        }

        Linha numero(BigDecimal valor, int estilo) {
            celulas.append("<c r=\"").append(proximaReferencia()).append("\" s=\"").append(estilo)
                    .append("\"><v>").append(valor.toPlainString()).append("</v></c>");
            return this;
        }

        Linha data(LocalDate valor, int estilo) {
            long serial = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), valor);
            celulas.append("<c r=\"").append(proximaReferencia()).append("\" s=\"").append(estilo)
                    .append("\"><v>").append(serial).append("</v></c>");
            return this;
        }

        Linha formula(String formula, BigDecimal resultado, int estilo) {
            celulas.append("<c r=\"").append(proximaReferencia()).append("\" s=\"").append(estilo)
                    .append("\"><f>").append(escapar(formula)).append("</f><v>").append(resultado.toPlainString()).append("</v></c>");
            return this;
        }
    }

    private static String escapar(String texto) {
        if (texto == null) return "";
        StringBuilder sb = new StringBuilder(texto.length());
        texto.codePoints().forEach(cp -> {
            switch (cp) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> {
                    boolean valido = cp == '\t' || cp == '\n' || cp == '\r' || (cp >= 0x20 && cp != 0xFFFE && cp != 0xFFFF);
                    if (valido) sb.appendCodePoint(cp);
                }
            }
        });
        return sb.toString();
    }

    private static void arquivo(ZipOutputStream zip, String nome, String conteudo) throws IOException {
        zip.putNextEntry(new ZipEntry(nome));
        zip.write(conteudo.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String tiposDeConteudo(int quantidadeAbas) {
        StringBuilder sb = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                """);
        for (int i = 1; i <= quantidadeAbas; i++) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        return sb.append("</Types>").toString();
    }

    private static String pastaDeTrabalho(List<Aba> abas) {
        StringBuilder sb = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                <sheets>""");
        for (int i = 0; i < abas.size(); i++) {
            sb.append("<sheet name=\"").append(escapar(abas.get(i).nome)).append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        sb.append("</sheets>");
        StringBuilder nomes = new StringBuilder();
        for (int i = 0; i < abas.size(); i++) {
            Aba aba = abas.get(i);
            if (aba.filtro == null) continue;
            String[] partes = aba.filtro.split(":");
            nomes.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(i).append("\" hidden=\"1\">'")
                    .append(escapar(aba.nome.replace("'", "''"))).append("'!")
                    .append(absoluta(partes[0])).append(':').append(absoluta(partes[1])).append("</definedName>");
        }
        if (!nomes.isEmpty()) sb.append("<definedNames>").append(nomes).append("</definedNames>");
        return sb.append("</workbook>").toString();
    }

    private static String absoluta(String referencia) {
        int i = 0;
        while (i < referencia.length() && Character.isLetter(referencia.charAt(i))) i++;
        return "$" + referencia.substring(0, i) + "$" + referencia.substring(i);
    }

    private static String relacoesDaPasta(int quantidadeAbas) {
        StringBuilder sb = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                """);
        for (int i = 1; i <= quantidadeAbas; i++) {
            sb.append("<Relationship Id=\"rId").append(i)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i).append(".xml\"/>");
        }
        sb.append("<Relationship Id=\"rId").append(quantidadeAbas + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        return sb.append("</Relationships>").toString();
    }

    private static String estilos() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <numFmts count="4">
                <numFmt numFmtId="164" formatCode="&quot;R$&quot; #,##0.00;-&quot;R$&quot; #,##0.00"/>
                <numFmt numFmtId="165" formatCode="+&quot;R$&quot; #,##0.00;-&quot;R$&quot; #,##0.00;&quot;R$&quot; #,##0.00"/>
                <numFmt numFmtId="166" formatCode="dd/mm/yyyy"/>
                <numFmt numFmtId="167" formatCode="0.0%"/>
                </numFmts>
                <fonts count="13">
                <font><sz val="11"/><color rgb="FF1F2937"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="16"/><color rgb="FF1F2937"/><name val="Calibri"/><family val="2"/></font>
                <font><sz val="10"/><color rgb="FF8B949E"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="11"/><color rgb="FF475569"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="11"/><color rgb="FF1F2937"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="14"/><color rgb="FF1F2937"/><name val="Calibri"/><family val="2"/></font>
                <font><sz val="11"/><color rgb="FF047857"/><name val="Calibri"/><family val="2"/></font>
                <font><sz val="11"/><color rgb="FFB91C1C"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="11"/><color rgb="FF047857"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="11"/><color rgb="FFB91C1C"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="14"/><color rgb="FF047857"/><name val="Calibri"/><family val="2"/></font>
                <font><b/><sz val="14"/><color rgb="FFB91C1C"/><name val="Calibri"/><family val="2"/></font>
                <font><u/><sz val="11"/><color rgb="FF2563EB"/><name val="Calibri"/><family val="2"/></font>
                </fonts>
                <fills count="3">
                <fill><patternFill patternType="none"/></fill>
                <fill><patternFill patternType="gray125"/></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/><bgColor indexed="64"/></patternFill></fill>
                </fills>
                <borders count="3">
                <border><left/><right/><top/><bottom/><diagonal/></border>
                <border><left/><right/><top/><bottom style="thin"><color rgb="FFCBD5E1"/></bottom><diagonal/></border>
                <border><left/><right/><top style="thin"><color rgb="FFCBD5E1"/></top><bottom/><diagonal/></border>
                </borders>
                <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                <cellXfs count="24">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                <xf numFmtId="0" fontId="3" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
                <xf numFmtId="164" fontId="4" fillId="2" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="166" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyAlignment="1"><alignment horizontal="left"/></xf>
                <xf numFmtId="0" fontId="4" fillId="2" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="167" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
                <xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
                <xf numFmtId="164" fontId="2" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>
                <xf numFmtId="166" fontId="2" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyAlignment="1"><alignment horizontal="left"/></xf>
                <xf numFmtId="164" fontId="5" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyAlignment="1"><alignment horizontal="left"/></xf>
                <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                <xf numFmtId="165" fontId="4" fillId="2" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="167" fontId="4" fillId="2" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="165" fontId="6" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>
                <xf numFmtId="165" fontId="7" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>
                <xf numFmtId="165" fontId="8" fillId="2" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="165" fontId="9" fillId="2" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="0" fontId="3" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
                <xf numFmtId="165" fontId="10" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyAlignment="1"><alignment horizontal="left"/></xf>
                <xf numFmtId="165" fontId="11" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyAlignment="1"><alignment horizontal="left"/></xf>
                <xf numFmtId="0" fontId="12" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                </cellXfs>
                <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
                </styleSheet>""";
    }
}
