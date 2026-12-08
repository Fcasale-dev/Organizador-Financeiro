package com.dashboard.finance_api.service;

import com.dashboard.finance_api.dto.RelatorioAnual;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.util.Mensagens;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class RelatorioAnualPdf {

    private static final float MARGEM = 40;
    private static final float LARGURA_UTIL = PDRectangle.A4.getWidth() - 2 * MARGEM;
    private static final float TOPO = PDRectangle.A4.getHeight() - MARGEM;
    private static final float FUNDO = MARGEM + 24;
    private static final float ALTURA_LINHA = 15;
    private static final float ENTRE_LINHAS = 10;

    private static final PDFont NORMAL = PDType1Font.HELVETICA;
    private static final PDFont NEGRITO = PDType1Font.HELVETICA_BOLD;

    private static final Color TEXTO = new Color(0x1f, 0x29, 0x37);
    private static final Color APAGADO = new Color(0x8b, 0x94, 0x9e);
    private static final Color VERDE = new Color(0x04, 0x78, 0x57);
    private static final Color VERMELHO = new Color(0xb9, 0x1c, 0x1c);
    private static final Color FUNDO_CABECALHO = new Color(0xf1, 0xf5, 0xf9);
    private static final Color FUNDO_ZEBRA = new Color(0xf8, 0xfa, 0xfc);
    private static final Color LINHA = new Color(0xe2, 0xe8, 0xf0);

    private enum Alinhamento { ESQUERDA, DIREITA }

    private record Coluna(String titulo, float largura, Alinhamento alinhamento, boolean quebra) {
        Coluna(String titulo, float largura, Alinhamento alinhamento) {
            this(titulo, largura, alinhamento, false);
        }
    }

    private record LinhaTabela(String[] celulas, Color[] cores, boolean total, boolean apagada) {
    }

    @Autowired
    private Mensagens mensagens;

    public byte[] gerar(RelatorioAnual relatorio, String nomeUsuario) throws IOException {
        Locale locale = LocaleContextHolder.getLocale();
        try (PDDocument documento = new PDDocument()) {
            Desenho d = new Desenho(documento, locale);
            String titulo = relatorio.mensal()
                    ? mensagens.get("relatorio.titulo.mensal", d.mesPorExtenso(relatorio.mesUnico()))
                    : mensagens.get("relatorio.titulo", String.valueOf(relatorio.ano()));

            PDDocumentInformation info = documento.getDocumentInformation();
            info.setTitle(titulo);
            info.setCreator("Organizador");

            d.novaPagina();
            cabecalho(d, relatorio, titulo, nomeUsuario);
            resumo(d, relatorio);
            notas(d, relatorio);
            if (!relatorio.mensal()) mesAMes(d, relatorio);
            categorias(d, mensagens.get("relatorio.categorias"), relatorio.categorias(), relatorio.saiu(),
                    relatorio.mensal() ? "relatorio.sem.gastos.mes" : "relatorio.sem.gastos");
            categorias(d, mensagens.get("relatorio.ganhos"), relatorio.ganhos(), relatorio.entrou(),
                    relatorio.mensal() ? "relatorio.sem.ganhos.mes" : "relatorio.sem.ganhos");
            foraDoExtrato(d, relatorio);
            detalhe(d, relatorio);
            d.fechar();
            rodapes(documento, titulo, d);

            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            documento.save(saida);
            return saida.toByteArray();
        }
    }

    private void cabecalho(Desenho d, RelatorioAnual relatorio, String titulo, String nomeUsuario) throws IOException {
        d.texto("Organizador", MARGEM, d.y, NEGRITO, 10, VERDE);
        String gerado = mensagens.get("relatorio.gerado.em", LocalDate.now().format(d.formatoData));
        d.textoDireita(gerado, MARGEM + LARGURA_UTIL, d.y, NORMAL, 9, APAGADO);
        d.y -= 26;
        d.texto(titulo, MARGEM, d.y, NEGRITO, 20, TEXTO);
        d.y -= 16;
        String periodo;
        if (relatorio.mensal()) {
            periodo = mensagens.get("relatorio.periodo.datas", relatorio.mesUnico().atDay(1).format(d.formatoData),
                    relatorio.mesUnico().atEndOfMonth().format(d.formatoData));
        } else {
            YearMonth ultimo = relatorio.meses().get(relatorio.meses().size() - 1).mes();
            String ate = d.locale.getLanguage().equals("en") ? d.nomeMes(ultimo)
                    : ultimo.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, d.locale);
            periodo = mensagens.get("relatorio.periodo", d.nomeMes(YearMonth.of(relatorio.ano(), 1)),
                    ate, String.valueOf(relatorio.ano()));
        }
        String linha = nomeUsuario == null || nomeUsuario.isBlank() ? periodo : nomeUsuario + "  ·  " + periodo;
        d.texto(linha, MARGEM, d.y, NORMAL, 10, APAGADO);
        d.y -= 14;
        d.linhaHorizontal(d.y, VERDE, 1.2f);
        d.y -= 24;
    }

    private void resumo(Desenho d, RelatorioAnual relatorio) throws IOException {
        float espaco = 12;
        float largura = (LARGURA_UTIL - 2 * espaco) / 3;
        float altura = 52;
        String[] rotulos = { mensagens.get("relatorio.entrou"), mensagens.get("relatorio.saiu"), mensagens.get("relatorio.saldo") };
        String[] valores = { d.moeda(relatorio.entrou()), d.moeda(relatorio.saiu()), d.saldo(relatorio.saldo()) };
        Color[] cores = { TEXTO, TEXTO, d.corDoSaldo(relatorio.saldo()) };
        for (int i = 0; i < 3; i++) {
            float x = MARGEM + i * (largura + espaco);
            d.retangulo(x, d.y - altura, largura, altura, FUNDO_CABECALHO);
            d.texto(rotulos[i], x + 12, d.y - 18, NORMAL, 9, APAGADO);
            d.texto(valores[i], x + 12, d.y - 38, NEGRITO, 15, cores[i]);
        }
        d.y -= altura + 18;
    }

    private void notas(Desenho d, RelatorioAnual relatorio) throws IOException {
        List<String> notas = new ArrayList<>();
        notas.add(mensagens.get("relatorio.nota.estorno"));
        if (relatorio.temPendentes()) notas.add(mensagens.get("relatorio.nota.pendente"));
        if (relatorio.temNaoSomadas()) notas.add(mensagens.get("relatorio.nota.fatura"));
        for (String nota : notas) {
            for (String parte : d.quebrar("•  " + nota, NORMAL, 8, LARGURA_UTIL)) {
                d.texto(parte, MARGEM, d.y, NORMAL, 8, APAGADO);
                d.y -= 11;
            }
        }
        d.y -= 14;
    }

    private void mesAMes(Desenho d, RelatorioAnual relatorio) throws IOException {
        d.tituloSecao(mensagens.get("relatorio.mes.a.mes"));
        List<Coluna> colunas = List.of(
                new Coluna(mensagens.get("relatorio.col.mes"), 175, Alinhamento.ESQUERDA),
                new Coluna(mensagens.get("relatorio.entrou"), 113, Alinhamento.DIREITA),
                new Coluna(mensagens.get("relatorio.saiu"), 113, Alinhamento.DIREITA),
                new Coluna(mensagens.get("relatorio.saldo"), LARGURA_UTIL - 401, Alinhamento.DIREITA));
        List<LinhaTabela> linhas = new ArrayList<>();
        for (RelatorioAnual.Mes mes : relatorio.meses()) {
            boolean vazio = mes.entrou().signum() == 0 && mes.saiu().signum() == 0;
            linhas.add(new LinhaTabela(
                    new String[] { d.nomeMes(mes.mes()), d.moeda(mes.entrou()), d.moeda(mes.saiu()), d.saldo(mes.saldo()) },
                    new Color[] { null, null, null, d.corDoSaldo(mes.saldo()) }, false, vazio));
        }
        linhas.add(new LinhaTabela(
                new String[] { mensagens.get("relatorio.total"), d.moeda(relatorio.entrou()), d.moeda(relatorio.saiu()), d.saldo(relatorio.saldo()) },
                new Color[] { null, null, null, d.corDoSaldo(relatorio.saldo()) }, true, false));
        d.tabela(colunas, linhas);
        d.y -= 22;
    }

    private void categorias(Desenho d, String titulo, List<RelatorioAnual.Categoria> lista, BigDecimal total,
                            String chaveVazio) throws IOException {
        d.garantir(60);
        d.tituloSecao(titulo);
        if (lista.isEmpty()) {
            d.texto(mensagens.get(chaveVazio), MARGEM, d.y, NORMAL, 9, APAGADO);
            d.y -= 30;
            return;
        }
        List<Coluna> colunas = List.of(
                new Coluna(mensagens.get("relatorio.col.categoria"), 290, Alinhamento.ESQUERDA),
                new Coluna(mensagens.get("relatorio.col.total"), 125, Alinhamento.DIREITA),
                new Coluna(mensagens.get("relatorio.col.percentual"), LARGURA_UTIL - 415, Alinhamento.DIREITA));
        List<LinhaTabela> linhas = new ArrayList<>();
        for (RelatorioAnual.Categoria categoria : lista) {
            String percentual = total.signum() > 0
                    ? d.percentual(categoria.total().doubleValue() / total.doubleValue())
                    : "-";
            linhas.add(new LinhaTabela(new String[] { categoria.nome(), d.moeda(categoria.total()), percentual },
                    new Color[3], false, false));
        }
        d.tabela(colunas, linhas);
        d.y -= 22;
    }

    private void foraDoExtrato(Desenho d, RelatorioAnual relatorio) throws IOException {
        d.garantir(70);
        d.tituloSecao(mensagens.get("relatorio.fora.titulo"));
        d.y -= 2;
        if (relatorio.foraDoExtrato().isEmpty()) {
            d.texto(mensagens.get("relatorio.fora.vazio"), MARGEM, d.y, NORMAL, 9, APAGADO);
            d.y -= 30;
            return;
        }
        for (String parte : d.quebrar(mensagens.get("relatorio.fora.explicacao"), NORMAL, 8, LARGURA_UTIL)) {
            d.texto(parte, MARGEM, d.y, NORMAL, 8, APAGADO);
            d.y -= 11;
        }
        d.y -= 2;
        List<Coluna> colunas = List.of(
                new Coluna(mensagens.get("relatorio.col.data"), 60, Alinhamento.ESQUERDA),
                new Coluna(mensagens.get("relatorio.col.descricao"), 200, Alinhamento.ESQUERDA, true),
                new Coluna(mensagens.get("relatorio.col.categoria"), 95, Alinhamento.ESQUERDA, true),
                new Coluna(mensagens.get("relatorio.col.origem"), 85, Alinhamento.ESQUERDA, true),
                new Coluna(mensagens.get("relatorio.col.valor"), LARGURA_UTIL - 440, Alinhamento.DIREITA));
        List<LinhaTabela> linhas = new ArrayList<>();
        for (RelatorioAnual.Linha linha : relatorio.foraDoExtrato()) {
            Transacoes t = linha.transacao();
            boolean entrada = t.getTipoTransacao() == TipoTransacao.ENTRADA;
            String categoria = t.getCategoria() != null ? t.getCategoria().getNomeCategoria() : mensagens.get("relatorio.sem.categoria");
            linhas.add(new LinhaTabela(
                    new String[] { t.getDataGasto().format(d.formatoData), t.getDescricao(), categoria,
                            origemForaDoExtrato(t), (entrada ? "+" : "-") + d.moeda(t.getAmount()) },
                    new Color[] { null, null, null, null, entrada ? VERDE : VERMELHO }, false, false));
        }
        if (relatorio.foraDoExtratoSaiu().signum() > 0) {
            linhas.add(new LinhaTabela(new String[] { "", mensagens.get("relatorio.fora.total.saidas"), "", "",
                    "-" + d.moeda(relatorio.foraDoExtratoSaiu()) }, new Color[] { null, null, null, null, VERMELHO }, true, false));
        }
        if (relatorio.foraDoExtratoEntrou().signum() > 0) {
            linhas.add(new LinhaTabela(new String[] { "", mensagens.get("relatorio.fora.total.entradas"), "", "",
                    "+" + d.moeda(relatorio.foraDoExtratoEntrou()) }, new Color[] { null, null, null, null, VERDE }, true, false));
        }
        d.tabela(colunas, linhas, mensagens.get("relatorio.continuacao", mensagens.get("relatorio.fora.titulo")));
        d.y -= 22;
    }

    private String origemForaDoExtrato(Transacoes t) {
        if (t.getImportacao() != null) {
            return "COMPROVANTE".equals(t.getImportacao().getTipo()) ? mensagens.get("relatorio.fora.comprovante")
                    : nomeOrigem(t.getTipoOrigem());
        }
        if (t.getTipoOrigem() == TipoOrigem.DINHEIRO) return nomeOrigem(t.getTipoOrigem());
        return mensagens.get("relatorio.fora.manual", nomeOrigem(t.getTipoOrigem()));
    }

    private void detalhe(Desenho d, RelatorioAnual relatorio) throws IOException {
        if (relatorio.mensal()) {
            d.garantir(28 + ALTURA_LINHA * 4);
            d.tituloSecao(mensagens.get("relatorio.detalhe.mes"));
        } else {
            d.novaPagina();
            d.tituloSecao(mensagens.get("relatorio.detalhe"));
        }
        d.y -= 14;
        List<Coluna> colunas = List.of(
                new Coluna(mensagens.get("relatorio.col.data"), 60, Alinhamento.ESQUERDA),
                new Coluna(mensagens.get("relatorio.col.descricao"), 170, Alinhamento.ESQUERDA, true),
                new Coluna(mensagens.get("relatorio.col.categoria"), 85, Alinhamento.ESQUERDA, true),
                new Coluna(mensagens.get("relatorio.col.origem"), 62, Alinhamento.ESQUERDA),
                new Coluna(mensagens.get("relatorio.col.tipo"), 58, Alinhamento.ESQUERDA),
                new Coluna(mensagens.get("relatorio.col.valor"), LARGURA_UTIL - 435, Alinhamento.DIREITA));

        for (RelatorioAnual.Mes mes : relatorio.meses()) {
            d.garantir(28 + ALTURA_LINHA * 3);
            String nomeDoMes = d.nomeMes(mes.mes()) + " " + mes.mes().getYear();
            d.texto(nomeDoMes, MARGEM, d.y, NEGRITO, 11, TEXTO);
            String totais = mensagens.get("relatorio.totais.mes", d.moeda(mes.entrou()), d.moeda(mes.saiu()), d.saldo(mes.saldo()));
            d.textoDireita(totais, MARGEM + LARGURA_UTIL, d.y, NORMAL, 8.5f, APAGADO);
            d.y -= 10;

            if (mes.linhas().isEmpty()) {
                d.y -= 8;
                d.texto(mensagens.get("relatorio.sem.movimento"), MARGEM, d.y, NORMAL, 8.5f, APAGADO);
                d.y -= 24;
                continue;
            }
            List<LinhaTabela> linhas = new ArrayList<>();
            for (RelatorioAnual.Linha linha : mes.linhas()) {
                linhas.add(linhaDoDetalhe(d, linha));
            }
            d.tabela(colunas, linhas, mensagens.get("relatorio.continuacao", nomeDoMes));
            d.y -= 20;
        }
    }

    private LinhaTabela linhaDoDetalhe(Desenho d, RelatorioAnual.Linha linha) {
        Transacoes t = linha.transacao();
        boolean entrada = t.getTipoTransacao() == TipoTransacao.ENTRADA;
        String marca = linha.pendente() ? "[" + mensagens.get("relatorio.marca.pendente") + "] "
                : linha.faturaRepetida() ? "[" + mensagens.get("relatorio.marca.nao.somado") + "] " : "";
        String tipo = linha.estorno() ? mensagens.get("relatorio.tipo.estorno")
                : mensagens.get(entrada ? "relatorio.tipo.entrada" : "relatorio.tipo.saida");
        String categoria = t.getCategoria() != null ? t.getCategoria().getNomeCategoria() : mensagens.get("relatorio.sem.categoria");
        String valor = (entrada ? "+" : "-") + d.moeda(t.getAmount());
        Color corValor = linha.somada() ? (entrada ? VERDE : VERMELHO) : null;
        return new LinhaTabela(
                new String[] { t.getDataGasto().format(d.formatoData), marca + t.getDescricao(), categoria,
                        nomeOrigem(t.getTipoOrigem()), tipo, valor },
                new Color[] { null, null, null, null, null, corValor }, false, !linha.somada());
    }

    private String nomeOrigem(TipoOrigem origem) {
        if (origem == null) return "-";
        return mensagens.get("relatorio.origem." + origem.name().toLowerCase(Locale.ROOT));
    }

    private void rodapes(PDDocument documento, String titulo, Desenho d) throws IOException {
        int total = documento.getNumberOfPages();
        for (int i = 0; i < total; i++) {
            PDPage pagina = documento.getPage(i);
            try (PDPageContentStream cs = new PDPageContentStream(documento, pagina, PDPageContentStream.AppendMode.APPEND, true, true)) {
                d.cs = cs;
                d.linhaHorizontal(MARGEM + 12, LINHA, 0.5f);
                d.texto("Organizador  ·  " + titulo, MARGEM, MARGEM, NORMAL, 8, APAGADO);
                d.textoDireita(mensagens.get("relatorio.pagina", String.valueOf(i + 1), String.valueOf(total)),
                        MARGEM + LARGURA_UTIL, MARGEM, NORMAL, 8, APAGADO);
            }
        }
    }

    private final class Desenho {
        final PDDocument documento;
        final NumberFormat formatoMoeda;
        final NumberFormat formatoPercentual;
        final DateTimeFormatter formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        final Locale locale;
        PDPageContentStream cs;
        float y;
        final Map<Integer, Boolean> caracteresAceitos = new HashMap<>();

        Desenho(PDDocument documento, Locale idioma) {
            this.documento = documento;
            this.locale = "en".equals(idioma.getLanguage()) ? Locale.forLanguageTag("en-GB") : Locale.forLanguageTag(Mensagens.PORTUGUES);
            this.formatoMoeda = NumberFormat.getCurrencyInstance(locale);
            this.formatoMoeda.setCurrency(Currency.getInstance("BRL"));
            this.formatoPercentual = NumberFormat.getPercentInstance(locale);
            this.formatoPercentual.setMaximumFractionDigits(1);
        }

        void novaPagina() throws IOException {
            fechar();
            PDPage pagina = new PDPage(PDRectangle.A4);
            documento.addPage(pagina);
            cs = new PDPageContentStream(documento, pagina);
            y = TOPO;
        }

        void fechar() throws IOException {
            if (cs != null) cs.close();
            cs = null;
        }

        boolean garantir(float altura) throws IOException {
            if (y - altura >= FUNDO) return false;
            novaPagina();
            return true;
        }

        String moeda(BigDecimal valor) {
            return formatoMoeda.format(valor).replace(' ', ' ').replace(' ', ' ');
        }

        String saldo(BigDecimal valor) {
            return (valor.signum() > 0 ? "+" : "") + moeda(valor);
        }

        String percentual(double fracao) {
            return formatoPercentual.format(fracao).replace(' ', ' ').replace(' ', ' ');
        }

        Color corDoSaldo(BigDecimal valor) {
            return valor.signum() > 0 ? VERDE : valor.signum() < 0 ? VERMELHO : null;
        }

        String nomeMes(YearMonth mes) {
            String nome = mes.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale);
            return Character.toUpperCase(nome.charAt(0)) + nome.substring(1);
        }

        String mesPorExtenso(YearMonth mes) {
            if (locale.getLanguage().equals("en")) return nomeMes(mes) + " " + mes.getYear();
            return mes.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale) + " de " + mes.getYear();
        }

        String limpar(String texto) {
            if (texto == null) return "";
            StringBuilder sb = new StringBuilder();
            texto.codePoints().forEach(cp -> {
                if (cp == ' ' || cp == ' ' || cp == '\t' || cp == '\n' || cp == '\r') {
                    sb.append(' ');
                    return;
                }
                if (Character.isISOControl(cp)) return;
                boolean aceito = caracteresAceitos.computeIfAbsent(cp, c -> {
                    try {
                        NORMAL.encode(new String(Character.toChars(c)));
                        NEGRITO.encode(new String(Character.toChars(c)));
                        return true;
                    } catch (IOException | IllegalArgumentException e) {
                        return false;
                    }
                });
                sb.append(aceito ? new String(Character.toChars(cp)) : "?");
            });
            return sb.toString();
        }

        float largura(String texto, PDFont fonte, float tamanho) throws IOException {
            return fonte.getStringWidth(texto) / 1000 * tamanho;
        }

        String cortar(String texto, PDFont fonte, float tamanho, float maximo) throws IOException {
            if (largura(texto, fonte, tamanho) <= maximo) return texto;
            String reticencias = "...";
            int fim = texto.length();
            while (fim > 0 && largura(texto.substring(0, fim) + reticencias, fonte, tamanho) > maximo) fim--;
            return texto.substring(0, fim).stripTrailing() + reticencias;
        }

        List<String> quebrarCelula(String texto, PDFont fonte, float tamanho, float maximo) throws IOException {
            List<String> linhas = new ArrayList<>();
            String atual = "";
            for (String palavra : texto.trim().split(" +")) {
                String tentativa = atual.isEmpty() ? palavra : atual + " " + palavra;
                if (largura(tentativa, fonte, tamanho) <= maximo) {
                    atual = tentativa;
                    continue;
                }
                if (!atual.isEmpty()) linhas.add(atual);
                atual = palavra;
                while (largura(atual, fonte, tamanho) > maximo && atual.length() > 1) {
                    int fim = atual.length() - 1;
                    while (fim > 1 && largura(atual.substring(0, fim), fonte, tamanho) > maximo) fim--;
                    linhas.add(atual.substring(0, fim));
                    atual = atual.substring(fim);
                }
            }
            if (!atual.isEmpty() || linhas.isEmpty()) linhas.add(atual);
            return linhas;
        }

        List<String> quebrar(String texto, PDFont fonte, float tamanho, float maximo) throws IOException {
            List<String> linhas = new ArrayList<>();
            StringBuilder atual = new StringBuilder();
            for (String palavra : limpar(texto).split(" ")) {
                String tentativa = atual.isEmpty() ? palavra : atual + " " + palavra;
                if (largura(tentativa, fonte, tamanho) > maximo && !atual.isEmpty()) {
                    linhas.add(atual.toString());
                    atual = new StringBuilder("   " + palavra);
                } else {
                    atual = new StringBuilder(tentativa);
                }
            }
            if (!atual.isEmpty()) linhas.add(atual.toString());
            return linhas;
        }

        void texto(String texto, float x, float yBase, PDFont fonte, float tamanho, Color cor) throws IOException {
            cs.beginText();
            cs.setFont(fonte, tamanho);
            cs.setNonStrokingColor(cor);
            cs.newLineAtOffset(x, yBase);
            cs.showText(limpar(texto));
            cs.endText();
        }

        void textoDireita(String texto, float xDireita, float yBase, PDFont fonte, float tamanho, Color cor) throws IOException {
            String limpo = limpar(texto);
            texto(limpo, xDireita - largura(limpo, fonte, tamanho), yBase, fonte, tamanho, cor);
        }

        void retangulo(float x, float yBase, float largura, float altura, Color cor) throws IOException {
            cs.setNonStrokingColor(cor);
            cs.addRect(x, yBase, largura, altura);
            cs.fill();
        }

        void linhaHorizontal(float yLinha, Color cor, float espessura) throws IOException {
            cs.setStrokingColor(cor);
            cs.setLineWidth(espessura);
            cs.moveTo(MARGEM, yLinha);
            cs.lineTo(MARGEM + LARGURA_UTIL, yLinha);
            cs.stroke();
        }

        void tituloSecao(String titulo) throws IOException {
            texto(titulo, MARGEM, y, NEGRITO, 13, TEXTO);
            y -= 12;
        }

        void tabela(List<Coluna> colunas, List<LinhaTabela> linhas) throws IOException {
            tabela(colunas, linhas, null);
        }

        void tabela(List<Coluna> colunas, List<LinhaTabela> linhas, String continuacao) throws IOException {
            float tamanho = 8.5f;
            cabecalhoTabela(colunas, tamanho);
            int indice = 0;
            for (LinhaTabela linha : linhas) {
                PDFont fonte = linha.total() ? NEGRITO : NORMAL;
                List<List<String>> textos = new ArrayList<>();
                int maisLinhas = 1;
                for (int c = 0; c < colunas.size(); c++) {
                    Coluna coluna = colunas.get(c);
                    String limpo = limpar(linha.celulas()[c]);
                    List<String> daCelula = coluna.quebra()
                            ? quebrarCelula(limpo, fonte, tamanho, coluna.largura() - 10)
                            : List.of(cortar(limpo, fonte, tamanho, coluna.largura() - 10));
                    textos.add(daCelula);
                    maisLinhas = Math.max(maisLinhas, daCelula.size());
                }
                float altura = ALTURA_LINHA + (maisLinhas - 1) * ENTRE_LINHAS;

                if (garantir(altura)) {
                    if (continuacao != null) {
                        texto(continuacao, MARGEM, y, NEGRITO, 9, APAGADO);
                        y -= 8;
                    }
                    cabecalhoTabela(colunas, tamanho);
                }
                float yLinha = y - altura;
                if (linha.total()) {
                    retangulo(MARGEM, yLinha, LARGURA_UTIL, altura, FUNDO_CABECALHO);
                } else if (indice % 2 == 1) {
                    retangulo(MARGEM, yLinha, LARGURA_UTIL, altura, FUNDO_ZEBRA);
                }
                float yPrimeira = y - ALTURA_LINHA + 4.5f;
                float x = MARGEM;
                for (int c = 0; c < colunas.size(); c++) {
                    Coluna coluna = colunas.get(c);
                    Color cor = linha.apagada() ? APAGADO : linha.cores()[c] != null ? linha.cores()[c] : TEXTO;
                    List<String> daCelula = textos.get(c);
                    for (int l = 0; l < daCelula.size(); l++) {
                        float yTexto = yPrimeira - l * ENTRE_LINHAS;
                        if (coluna.alinhamento() == Alinhamento.DIREITA) {
                            textoDireita(daCelula.get(l), x + coluna.largura() - 5, yTexto, fonte, tamanho, cor);
                        } else {
                            texto(daCelula.get(l), x + 5, yTexto, fonte, tamanho, cor);
                        }
                    }
                    x += coluna.largura();
                }
                y = yLinha;
                indice++;
            }
            linhaHorizontal(y, LINHA, 0.5f);
        }

        private void cabecalhoTabela(List<Coluna> colunas, float tamanho) throws IOException {
            float yLinha = y - ALTURA_LINHA - 2;
            retangulo(MARGEM, yLinha, LARGURA_UTIL, ALTURA_LINHA + 2, FUNDO_CABECALHO);
            float x = MARGEM;
            for (Coluna coluna : colunas) {
                if (coluna.alinhamento() == Alinhamento.DIREITA) {
                    textoDireita(coluna.titulo(), x + coluna.largura() - 5, yLinha + 5.5f, NEGRITO, tamanho, APAGADO);
                } else {
                    texto(coluna.titulo(), x + 5, yLinha + 5.5f, NEGRITO, tamanho, APAGADO);
                }
                x += coluna.largura();
            }
            y = yLinha;
        }
    }
}
