package com.dashboard.finance_api.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.util.ErroNegocio;
import com.dashboard.finance_api.util.Mensagens;
import com.fasterxml.jackson.databind.JsonNode;

@Service
public class ProcessamentoService {
    @Autowired
    private Mensagens mensagens;

    @Autowired
    private GeminiClient gemini;

    @Autowired
    private ConsultaCnpjService consultaCnpj;

    private static final String INSTRUCAO_NOTA =
            "Analise esta imagem de uma NOTA FISCAL ou cupom fiscal de compra. " +
            "Primeiro diga se a imagem É mesmo uma nota fiscal ou cupom fiscal de compra. " +
            "Extraia exatamente 6 informações: " +
            "0) ehNotaFiscal: true se for nota/cupom fiscal de compra; false se for qualquer outra coisa " +
            "(foto comum, print de tela, comprovante de Pix, boleto, documento pessoal etc.). Se for false, deixe os outros campos como null; " +
            "1) nomeEstabelecimento: o nome fantasia ou razão social do estabelecimento, se estiver impresso na nota. " +
            "Se não houver nome legível (comum em quiosques que só exibem dados fiscais), deixe este campo como null; " +
            "2) cnpj: o número do CNPJ do estabelecimento emissor, apenas os dígitos (sem pontos, barras ou traços). " +
            "Se não houver CNPJ visível, deixe como null; " +
            "3) valorTotal: o valor TOTAL da compra (procure por 'TOTAL', 'VALOR TOTAL' ou 'VALOR A PAGAR' " +
            "— nunca use subtotal ou valor de item individual). Se o total não estiver legível, deixe como null (não estime); " +
            "4) data: a data de emissão da nota, no formato YYYY-MM-DD. Se não estiver legível, deixe como null; " +
            "5) chaveAcesso: a 'Chave de acesso' da nota (44 dígitos, às vezes impressa em grupos de 4), só os dígitos. " +
            "Se não estiver legível por inteiro, deixe como null (não invente nem complete dígitos). " +
            "Retorne APENAS um JSON válido, sem markdown, sem blocos de código, com esta estrutura exata: " +
            "{\"ehNotaFiscal\": true, \"nomeEstabelecimento\": \"...\", \"cnpj\": \"...\", \"valorTotal\": 0.00, \"data\": \"YYYY-MM-DD\", \"chaveAcesso\": \"...\"}";

    private static final Pattern ID_PIX = Pattern.compile("\\bE\\d{20}[A-Za-z0-9]{11}\\b");

    public Transacoes lerComprovante(MultipartFile arquivo, Usuario usuario) {
        try {
            byte[] bytes = arquivo.getBytes();
            if (detectarTipo(bytes) != TipoArquivo.PDF) throw new ErroNegocio("erro.comprovante.so.pdf");
            String texto = textoDoPdf(bytes);
            if (texto == null) throw new ErroNegocio("erro.pdf.sem.texto");

            if (pareceExtratoOuFatura(texto)) {
                throw new ErroNegocio(detectarTipoDeDocumento(texto) == TipoOrigem.CARTAO_CREDITO
                        ? "erro.comprovante.parece.fatura" : "erro.comprovante.parece.extrato");
            }
            Transacoes lidaPorCodigo = lerComprovantePorRotulos(texto, usuario);
            if (lidaPorCodigo == null) throw new ErroNegocio("erro.nao.e.comprovante");
            return lidaPorCodigo;
        } catch (Exception e) {
            throw erroDeLeitura(e, "erro.ler.comprovante");
        }
    }

    public Transacoes lerNotaFiscal(MultipartFile arquivo, Usuario usuario) {
        try {
            if (detectarTipo(arquivo.getBytes()) == TipoArquivo.PDF) throw new ErroNegocio("erro.nota.so.foto");
            JsonNode dados = gemini.extrairJson(prepararImagemParaIA(arquivo), INSTRUCAO_NOTA);
            if (!dados.path("ehNotaFiscal").asBoolean(false)) throw new ErroNegocio("erro.nao.e.nota");
            BigDecimal valor = valorDaNota(dados);
            if (valor == null) throw new ErroNegocio("erro.nota.sem.valor");
            LocalDate data = dataDaNota(dados);
            if (data == null) throw new ErroNegocio("erro.nota.sem.data");

            String nome = textoPreenchido(dados, "nomeEstabelecimento");
            String cnpj = textoPreenchido(dados, "cnpj");
            String descricao;
            if (nome != null) {
                descricao = nome;
            } else if (cnpj != null) {
                String nomeConsultado = consultaCnpj.nomeDaEmpresa(cnpj);
                descricao = nomeConsultado != null ? nomeConsultado : "CNPJ: " + ConsultaCnpjService.formatar(cnpj);
            } else {
                descricao = "Estabelecimento Desconhecido";
            }

            Transacoes t = transacaoPendente(usuario, descricao, valor.toPlainString(), data.toString(), TipoOrigem.NOTA_FISCAL);
            String chave = textoPreenchido(dados, "chaveAcesso");
            String chaveDigitos = chave == null ? null : chave.replaceAll("\\D", "");
            t.setIdentificadorDocumento(chaveDigitos != null && chaveDigitos.length() == 44 ? "NFE" + chaveDigitos : null);
            return t;
        } catch (Exception e) {
            throw erroDeLeitura(e, "erro.ler.nota");
        }
    }

    private Transacoes transacaoPendente(Usuario usuario, String descricao, String valor, String data, TipoOrigem origem) {
        Transacoes t = new Transacoes();
        t.setUsuario(usuario);
        t.setDescricao(descricao);
        t.setAmount(new BigDecimal(valor).abs());
        t.setDataGasto(LocalDate.parse(data, DateTimeFormatter.ISO_DATE));
        t.setTipoOrigem(origem);
        t.setTipoTransacao(TipoTransacao.SAIDA);
        t.setStatus(StatusTransacao.PENDENTE);
        return t;
    }

    private String textoDoPdf(byte[] bytes) {
        if (detectarTipo(bytes) != TipoArquivo.PDF) return null;
        try (PDDocument document = carregarPdf(bytes)) {
            String texto = new PDFTextStripper().getText(document);
            return texto.isBlank() ? null : texto;
        } catch (Exception e) {
            return null;
        }
    }

    private static final Pattern VALOR_REAIS = Pattern.compile("R\\$\\s*(\\d{1,3}(?:\\.\\d{3})*,\\d{2})");
    private static final Pattern DATA_COMPLETA = Pattern.compile("\\b(\\d{2})/(\\d{2})/(\\d{4})\\b");

    Transacoes lerComprovantePorRotulos(String texto, Usuario usuario) {
        texto = texto.replaceAll("[\\u00A0\\u2007\\u202F]", " ");
        List<String> linhas = texto.lines().map(String::trim).filter(l -> !l.isEmpty()).toList();
        Map<String, String> campos = new HashMap<>();
        for (int i = 0; i + 1 < linhas.size(); i++) {
            campos.putIfAbsent(semAcentosMinusculo(linhas.get(i)), linhas.get(i + 1));
        }
        String textoNormalizado = semAcentosMinusculo(texto);

        String linhaValor = primeiroCampo(campos, "valor pago", "valor recebido", "valor da transferencia",
                "valor do pagamento", "valor total", "valor");
        Matcher mValor = linhaValor == null ? null : VALOR_REAIS.matcher(linhaValor);
        if (mValor == null || !mValor.find()) return null;
        BigDecimal valor = converterValor(mValor.group(1));
        if (valor.signum() <= 0) return null;

        LocalDate data = dataDaLinha(primeiroCampo(campos, "data e hora da transacao", "data da transacao", "data e hora"));
        if (data == null) {
            int titulo = indiceDoTitulo(linhas);
            if (titulo >= 0 && titulo + 1 < linhas.size()) data = dataDaLinha(linhas.get(titulo + 1));
        }
        if (data == null) return null;

        boolean boleto = campos.containsKey("codigo de barras") || campos.containsKey("linha digitavel")
                || campos.containsKey("nome do beneficiario");
        boolean pix = !boleto && (textoNormalizado.contains("pix") || ID_PIX.matcher(texto).find());
        if (!boleto && !pix) return null;

        TipoTransacao direcao = direcaoDoComprovante(campos, linhas, usuario);
        String descricao = boleto
                ? primeiroCampo(campos, "nome do beneficiario", "beneficiario", "razao social do beneficiario")
                : direcao == TipoTransacao.ENTRADA
                    ? primeiroCampo(campos, "de", "nome do pagador", "pagador", "dados do pagador")
                    : primeiroCampo(campos, "para", "nome do recebedor", "recebedor", "favorecido", "nome do favorecido");
        if (descricao == null || descricao.isBlank()) descricao = boleto ? "Pagamento de boleto" : "Pix";

        Transacoes t = new Transacoes();
        t.setUsuario(usuario);
        t.setDescricao(descricao.trim());
        t.setAmount(valor);
        t.setDataGasto(data);
        t.setTipoOrigem(boleto ? TipoOrigem.BOLETO : TipoOrigem.PIX);
        t.setTipoTransacao(direcao);
        t.setStatus(StatusTransacao.CONFIRMADA);

        Matcher idPix = ID_PIX.matcher(texto);
        if (pix && idPix.find()) {
            t.setIdentificadorDocumento(idPix.group().toUpperCase());
        } else {
            String autenticacao = normalizarIdentificador(primeiroCampo(campos,
                    "autenticacao bancaria", "autenticacao", "codigo de autenticacao", "autenticacao mecanica"));
            t.setIdentificadorDocumento(autenticacao == null ? null : (boleto ? "BOL" : "AUT") + autenticacao);
        }
        return t;
    }

    private boolean pareceExtratoOuFatura(String texto) {
        long movimentacoes = texto.lines().map(String::trim)
                .map(LINHA_MOVIMENTACAO::matcher)
                .filter(m -> m.matches() && m.group(1) != null)
                .count();
        return movimentacoes >= 3;
    }

    private TipoTransacao direcaoDoComprovante(Map<String, String> campos, List<String> linhas, Usuario usuario) {
        int titulo = indiceDoTitulo(linhas);
        String tituloNormalizado = titulo >= 0 ? semAcentosMinusculo(linhas.get(titulo)) : "";
        if (tituloNormalizado.contains("recebid") || tituloNormalizado.contains("recebimento")
                || campos.containsKey("valor recebido")) {
            return TipoTransacao.ENTRADA;
        }
        String nome = usuario == null || usuario.getNome() == null ? "" : semAcentosMinusculo(usuario.getNome()).trim();
        String primeiroNome = nome.split("\\s+")[0];
        if (primeiroNome.length() >= 3) {
            Pattern palavra = Pattern.compile("\\b" + Pattern.quote(primeiroNome) + "\\b");
            String para = campos.get("para");
            String de = campos.get("de");
            boolean euRecebo = para != null && palavra.matcher(semAcentosMinusculo(para)).find();
            boolean euPago = de != null && palavra.matcher(semAcentosMinusculo(de)).find();
            if (euRecebo && !euPago) return TipoTransacao.ENTRADA;
        }
        return TipoTransacao.SAIDA;
    }

    private int indiceDoTitulo(List<String> linhas) {
        for (int i = 0; i < Math.min(linhas.size(), 6); i++) {
            String l = semAcentosMinusculo(linhas.get(i));
            if (l.contains("comprovante") || l.contains("pix")) return i;
        }
        return -1;
    }

    private LocalDate dataDaLinha(String linha) {
        if (linha == null) return null;
        Matcher m = DATA_COMPLETA.matcher(linha);
        if (!m.find()) return null;
        try {
            return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        } catch (DateTimeException e) {
            return null;
        }
    }

    private String primeiroCampo(Map<String, String> campos, String... rotulos) {
        for (String rotulo : rotulos) {
            String valor = campos.get(rotulo);
            if (valor != null && !valor.isBlank()) return valor.trim();
        }
        return null;
    }

    private String normalizarIdentificador(String bruto) {
        if (bruto == null) return null;
        String id = bruto.toUpperCase().replaceAll("[^A-Z0-9]", "");
        if (id.length() < 10 || id.length() > 100 || !id.matches(".*\\d.*")) return null;
        return id;
    }

    private BigDecimal valorDaNota(JsonNode dados) {
        JsonNode campo = dados.path("valorTotal");
        BigDecimal valor;
        if (campo.isNumber()) {
            valor = campo.decimalValue();
        } else {
            String texto = textoPreenchido(dados, "valorTotal");
            if (texto == null) return null;
            texto = texto.replaceAll("R\\$|\\s", "");
            if (texto.contains(",")) texto = texto.replace(".", "").replace(",", ".");
            try {
                valor = new BigDecimal(texto);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return valor.signum() > 0 ? valor : null;
    }

    private LocalDate dataDaNota(JsonNode dados) {
        String texto = textoPreenchido(dados, "data");
        if (texto == null) return null;
        try {
            return LocalDate.parse(texto, DateTimeFormatter.ISO_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private String textoPreenchido(JsonNode dados, String campo) {
        String valor = dados.path(campo).asText(null);
        return valor == null || valor.isBlank() || "null".equalsIgnoreCase(valor) ? null : valor;
    }

    private GeminiClient.Imagem prepararImagemParaIA(MultipartFile arquivo) throws IOException {
        byte[] bytes = arquivo.getBytes();
        return switch (detectarTipo(bytes)) {
            case JPEG -> new GeminiClient.Imagem(Base64.getEncoder().encodeToString(bytes), "image/jpeg");
            case PNG -> new GeminiClient.Imagem(Base64.getEncoder().encodeToString(bytes), "image/png");
            case WEBP -> new GeminiClient.Imagem(Base64.getEncoder().encodeToString(bytes), "image/webp");
            case PDF, DESCONHECIDO -> throw new ErroNegocio("erro.formato.nao.suportado");
        };
    }

    private static final int MAX_PAGINAS_PDF = 50;
    private static final long MAX_MEMORIA_PDF = 100L * 1024 * 1024;

    private static final String VALOR_BR = "-?\\s?(?:R\\$\\s?)?\\d{1,3}(?:\\.\\d{3})*,\\d{2}-?";

    // [data] descrição valor [saldo]: a data falta quando o banco só a imprime na 1ª movimentação do dia.
    private static final Pattern LINHA_MOVIMENTACAO = Pattern.compile(
            "^(\\d{2}/\\d{2}(?:/\\d{4})?)?\\s*(.+?)\\s+(" + VALOR_BR + ")(?:\\s+" + VALOR_BR + ")?\\s*$");

    private static final Pattern MES_POR_EXTENSO = Pattern.compile(
            "(?i)(janeiro|fevereiro|março|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro)\\s*/\\s*(\\d{4})");
    private static final List<String> MESES = List.of("janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro");

    private static final Pattern VENCIMENTO = Pattern.compile("(?i)Vencimento[^0-9]{0,20}(\\d{2})/(\\d{2})/(\\d{4})");

    private static final List<Pattern> MARCAS_FATURA_CARTAO = List.of(
            Pattern.compile("vencimento\\D{0,20}\\d{2}/\\d{2}/\\d{4}"),
            Pattern.compile("total (a pagar|da fatura)"),
            Pattern.compile("pagamento minimo"),
            Pattern.compile("limite (de credito|disponivel|total)"),
            Pattern.compile("\\bfatura\\b"),
            Pattern.compile("melhor dia (de|para) compra"));

    private static final List<Pattern> MARCAS_EXTRATO_CONTA = List.of(
            Pattern.compile("\\bextrato\\b"),
            Pattern.compile("conta corrente"),
            Pattern.compile("\\bagencia\\b"),
            Pattern.compile("saldo (anterior )?em \\d{2}/\\d{2}"),
            Pattern.compile("saldo disponivel"),
            Pattern.compile("movimentacao"));

    private static final class Lancamento {
        final Transacoes transacao;
        final StringBuilder descricao;
        String sufixo = "";
        int linhasDeContinuacao = 0;

        Lancamento(Transacoes transacao, String descricao) {
            this.transacao = transacao;
            this.descricao = new StringBuilder(descricao);
        }
    }

    public List<Transacoes> processarExtratoPdf(MultipartFile arquivo, Usuario usuario, TipoOrigem origem) {
        List<Lancamento> lancamentos = new ArrayList<>();
        try (PDDocument document = carregarPdf(arquivo.getBytes())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            String primeiraPagina = textoDaPagina(stripper, document, 1);
            StringBuilder documentoInteiro = new StringBuilder(primeiraPagina);
            for (int pagina = 2; pagina <= document.getNumberOfPages(); pagina++) {
                documentoInteiro.append('\n').append(textoDaPagina(stripper, document, pagina));
            }
            // O consolidado traz resumo do cartão na 1ª página e empata a contagem de marcas.
            boolean consolidado = LeitorSantanderConsolidado.reconhece(documentoInteiro.toString());

            TipoOrigem tipoDetectado = consolidado ? TipoOrigem.CONTA_BANCARIA : detectarTipoDeDocumento(primeiraPagina);
            if (tipoDetectado != null && tipoDetectado != origem) {
                throw new ErroNegocio(tipoDetectado == TipoOrigem.CARTAO_CREDITO
                        ? "erro.tipo.parece.cartao" : "erro.tipo.parece.conta");
            }

            LocalDate vencimento = extrairVencimento(primeiraPagina);
            LocalDate dataDaFatura = origem == TipoOrigem.CARTAO_CREDITO ? vencimento : null;

            YearMonth referencia = extrairMesPorExtenso(primeiraPagina);
            if (referencia == null && vencimento != null) referencia = YearMonth.from(vencimento);

            if (consolidado) return LeitorSantanderConsolidado.ler(documentoInteiro.toString(), referencia, usuario);

            boolean temTexto = false;

            for (int pagina = 1; pagina <= document.getNumberOfPages(); pagina++) {
                String texto = pagina == 1 ? primeiraPagina : textoDaPagina(stripper, document, pagina);
                temTexto |= !texto.isBlank();

                String ultimaData = null;
                Lancamento ultimo = null;

                for (String linhaBruta : texto.split("\\r?\\n")) {
                    String linha = linhaBruta.trim();
                    if (linha.isEmpty()) continue;

                    Matcher m = LINHA_MOVIMENTACAO.matcher(linha);
                    if (!m.matches()) {
                        if (ultimo != null && ehContinuacaoDeDescricao(linha)) {
                            if (!ehLinhaDeContaOuDocumento(linha) && ultimo.linhasDeContinuacao < 2) {
                                ultimo.descricao.append(' ').append(linha);
                                ultimo.linhasDeContinuacao++;
                            }
                        } else {
                            ultimaData = null;
                            ultimo = null;
                        }
                        continue;
                    }

                    String dataStr = m.group(1);

                    String descricao = m.group(2).trim().replaceAll("\\s+\\d{5,}$", "");
                    String descUpper = descricao.toUpperCase();
                    ultimo = null;

                    if (descUpper.contains("SALDO") || descUpper.contains("TOTAL")) {
                        ultimaData = null;
                        continue;
                    }

                    boolean encargoSemData = false;
                    if (dataStr != null) {
                        ultimaData = dataStr;
                    } else if (ultimaData != null && origem != TipoOrigem.CARTAO_CREDITO) {
                        dataStr = ultimaData;
                    } else if (dataDaFatura != null && ehEncargoDoCartao(descricao) && descricao.equals(descUpper)) {
                        encargoSemData = true;
                    } else {
                        continue;
                    }

                    BigDecimal valor = converterValor(m.group(3));

                    if (valor.signum() == 0) continue;

                    if (origem == TipoOrigem.CARTAO_CREDITO && ehPagamentoDeFatura(descricao)) continue;

                    TipoOrigem origemFinal = classificarOrigemPorTexto(descricao, origem);
                    Transacoes t = new Transacoes();
                    t.setUsuario(usuario);
                    t.setTipoOrigem(origemFinal);
                    t.setTipoTransacao(resolverDirecaoNoPdf(descricao, origemFinal, valor));
                    t.setAmount(valor.abs());

                    Lancamento lancamento = new Lancamento(t, descricao);
                    LocalDate dataReal;
                    try {
                        dataReal = encargoSemData ? dataDaFatura : montarData(dataStr, referencia);
                    } catch (DateTimeException | NumberFormatException e) {
                        continue;
                    }
                    if (dataDaFatura != null) {
                        t.setDataGasto(dataDaFatura);
                        if (!dataReal.equals(dataDaFatura)) {
                            lancamento.sufixo = " " + mensagens.emPortugues("extrato.compra.em",
                                    dataReal.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
                        }
                    } else {
                        t.setDataGasto(dataReal);
                    }

                    if (origem != TipoOrigem.CONTA_BANCARIA || !ehMovimentoComPoupanca(descUpper)) {
                        lancamentos.add(lancamento);
                    }
                    ultimo = lancamento;
                }
            }

            if (!temTexto) {
                throw new ErroNegocio("erro.pdf.sem.texto");
            }
        } catch (Exception e) {
            throw erroDeLeitura(e, "erro.ler.extrato");
        }

        List<Transacoes> lista = new ArrayList<>();
        for (Lancamento l : lancamentos) {
            l.transacao.setDescricao(l.descricao + l.sufixo);
            lista.add(l.transacao);
        }
        return lista;
    }

    private static boolean ehMovimentoComPoupanca(String descUpper) {
        String d = descUpper.replace("Ç", "C").replace("Ã", "A");
        return d.contains("APLICACAO POUPANCA") || d.contains("APLIC POUP") || d.contains("APLICACAO EM POUPANCA")
                || d.contains("RESGATE POUPANCA") || d.contains("RESG POUP") || d.contains("RESGATE DE POUPANCA")
                || d.contains("TRANSFERENCIA PARA CONTA POUPANCA") || d.contains("TRANSF PARA POUPANCA");
    }

    private String textoDaPagina(PDFTextStripper stripper, PDDocument document, int pagina) throws IOException {
        stripper.setStartPage(pagina);
        stripper.setEndPage(pagina);
        return stripper.getText(document);
    }

    private TipoOrigem detectarTipoDeDocumento(String primeiraPagina) {
        String texto = semAcentosMinusculo(primeiraPagina);
        long marcasCartao = MARCAS_FATURA_CARTAO.stream().filter(p -> p.matcher(texto).find()).count();
        long marcasConta = MARCAS_EXTRATO_CONTA.stream().filter(p -> p.matcher(texto).find()).count();

        if (marcasCartao >= 2 && marcasCartao > marcasConta) return TipoOrigem.CARTAO_CREDITO;
        if (marcasConta >= 2 && marcasConta > marcasCartao) return TipoOrigem.CONTA_BANCARIA;
        return null;
    }

    private YearMonth extrairMesPorExtenso(String primeiraPagina) {
        Matcher m = MES_POR_EXTENSO.matcher(primeiraPagina);
        return m.find() ? YearMonth.of(Integer.parseInt(m.group(2)), MESES.indexOf(semAcentosMinusculo(m.group(1))) + 1) : null;
    }

    private LocalDate extrairVencimento(String primeiraPagina) {
        Matcher m = VENCIMENTO.matcher(primeiraPagina);
        if (!m.find()) return null;
        try {
            return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        } catch (DateTimeException e) {
            return null;
        }
    }

    // Nenhuma transação é posterior ao mês de referência: mês maior é do ano anterior (parcela de dezembro na fatura de março).
    private LocalDate montarData(String data, YearMonth referencia) {
        String[] partes = data.split("/");
        int dia = Integer.parseInt(partes[0]);
        int mes = Integer.parseInt(partes[1]);
        if (partes.length == 3) return LocalDate.of(Integer.parseInt(partes[2]), mes, dia);
        if (referencia == null) return LocalDate.of(LocalDate.now().getYear(), mes, dia);
        int ano = mes > referencia.getMonthValue() ? referencia.getYear() - 1 : referencia.getYear();
        return LocalDate.of(ano, mes, dia);
    }

    private boolean ehContinuacaoDeDescricao(String linha) {
        return linha.length() <= 60
                && linha.chars().anyMatch(Character::isLetter)
                && linha.equals(linha.toUpperCase());
    }

    private boolean ehLinhaDeContaOuDocumento(String linha) {
        return linha.matches("(?i)^(DE|PARA|AG|AGENCIA|AGÊNCIA|CONTA|C/C|CPF|CNPJ)\\b.*")
                || linha.matches(".*\\d{4}\\.\\d{2}\\.\\d{6}-\\d.*");
    }

    private TipoTransacao resolverDirecaoNoPdf(String descricao, TipoOrigem origem, BigDecimal valor) {
        String desc = descricao.toUpperCase();
        if (desc.contains("ENVIADO")) return TipoTransacao.SAIDA;
        if (desc.contains("RECEBIDO")) return TipoTransacao.ENTRADA;
        if (origem == TipoOrigem.BOLETO) return TipoTransacao.SAIDA;

        if (origem == TipoOrigem.CARTAO_CREDITO) return direcaoNaFatura(descricao, valor);
        return valor.signum() < 0 ? TipoTransacao.SAIDA : TipoTransacao.ENTRADA;
    }

    public void conferirTipoDeComprovante(byte[] bytes) {
        if (detectarTipo(bytes) != TipoArquivo.PDF) throw new ErroNegocio("erro.comprovante.so.pdf");
    }

    public void conferirTipoDeNotaFiscal(byte[] bytes) {
        if (detectarTipo(bytes) == TipoArquivo.PDF) throw new ErroNegocio("erro.nota.so.foto");
    }

    private enum TipoArquivo { PDF, JPEG, PNG, WEBP, DESCONHECIDO }

    private TipoArquivo detectarTipo(byte[] b) {
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') return TipoArquivo.PDF;
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return TipoArquivo.JPEG;
        if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return TipoArquivo.PNG;
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return TipoArquivo.WEBP;
        return TipoArquivo.DESCONHECIDO;
    }

    // Só em memória e com limite de memória e de páginas, para PDF malicioso não derrubar a API.
    private PDDocument carregarPdf(byte[] bytes) throws IOException {
        if (detectarTipo(bytes) != TipoArquivo.PDF) {
            throw new ErroNegocio("erro.pdf.invalido");
        }
        PDDocument document = PDDocument.load(bytes, "", null, null, MemoryUsageSetting.setupMainMemoryOnly(MAX_MEMORIA_PDF));
        if (document.getNumberOfPages() > MAX_PAGINAS_PDF) {
            document.close();
            throw new ErroNegocio("erro.pdf.paginas", MAX_PAGINAS_PDF);
        }
        return document;
    }

    private BigDecimal converterValor(String bruto) {
        String v = bruto.trim();
        boolean negativo = v.startsWith("-") || v.endsWith("-") || (v.startsWith("(") && v.endsWith(")"));
        v = v.replaceAll("[^0-9.,]", "");

        int ultimaVirgula = v.lastIndexOf(',');
        int ultimoPonto = v.lastIndexOf('.');
        if (ultimaVirgula > ultimoPonto) {
            v = v.replace(".", "").replace(",", ".");
        } else if (ultimaVirgula >= 0) {
            v = v.replace(",", "");
        } else if (v.matches("\\d{1,3}(\\.\\d{3})+")) {
            v = v.replace(".", "");
        }

        BigDecimal numero = new BigDecimal(v);
        return negativo ? numero.negate() : numero;
    }

    private TipoOrigem classificarOrigemPorTexto(String descricao, TipoOrigem origemPadrao) {
        if (origemPadrao == TipoOrigem.CARTAO_CREDITO) return origemPadrao;
        String desc = descricao.toUpperCase();
        if (desc.contains("PIX")) return TipoOrigem.PIX;
        if (desc.contains("BOLETO") || desc.contains("TITULO") || desc.contains("TÍTULO")) return TipoOrigem.BOLETO;
        return origemPadrao;
    }

    private boolean ehPagamentoDeFatura(String descricao) {
        String desc = semAcentosMinusculo(descricao);
        if (ehCreditoDeFatura(desc)) return false;
        return desc.contains("pagamento") || desc.contains("pagto") || desc.contains("deb autom");
    }

    private boolean ehCreditoDeFatura(String descricao) {
        String desc = semAcentosMinusculo(descricao);
        return desc.contains("estorno") || desc.contains("devolucao") || desc.contains("reembolso")
                || desc.contains("cashback") || desc.startsWith("credito") || desc.startsWith("cred ");
    }

    private boolean ehEncargoDoCartao(String descricao) {
        String desc = semAcentosMinusculo(descricao);
        return desc.matches(".*\\b(iof|anuidade|encargos?|juros|multa|tarifa|mora)\\b.*");
    }

    private TipoTransacao direcaoNaFatura(String descricao, BigDecimal valor) {
        return valor.signum() < 0 || ehCreditoDeFatura(descricao) ? TipoTransacao.ENTRADA : TipoTransacao.SAIDA;
    }

    private static String semAcentosMinusculo(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }

    private ErroNegocio erroDeLeitura(Exception e, String chave) {
        if (e instanceof ErroNegocio erro) return erro;
        System.err.println("Falha ao ler arquivo (" + chave + "): " + e.getClass().getSimpleName());
        return new ErroNegocio(chave);
    }
}
