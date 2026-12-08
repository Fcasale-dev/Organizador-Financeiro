package com.dashboard.finance_api.extratos;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class GeradorExtratosTeste {
    private static final PDFont NORMAL = PDType1Font.HELVETICA;
    private static final PDFont NEGRITO = PDType1Font.HELVETICA_BOLD;

    private static final float X_DATA = 40, X_DESC = 82, X_DOC = 330, X_MOV = 470, X_SALDO = 555;

    public static void main(String[] args) throws IOException {
        File pasta = new File(args.length > 0 ? args[0] : "src/test/resources/extratos");
        pasta.mkdirs();
        gerarExtratoConta(new File(pasta, "extrato-conta-teste-outubro-2026.pdf"));
        gerarFaturaCartao(new File(pasta, "fatura-cartao-teste-vencimento-11-2026.pdf"));
        gerarFaturaCartaoCasosChatos(new File(pasta, "fatura-cartao-teste-casos-12-2026.pdf"));

        gerarComprovante(new File(pasta, "comprovante-teste-pix-enviado.pdf"), "Comprovante do Pix", new String[][]{
                {"05/11/2026 - 14:32:10", null},
                {"Valor pago", "R$\u00A01.250,00"},
                {"Identificação do pagamento", "pedido123456"},
                {"Forma de pagamento", "Ag 0000 Cc 0000000-0"},
                {"Dados do recebedor", null}, {"Para", "Loja Ficticia Exemplo"}, {"CNPJ", "00.***.***/0001-0*"},
                {"Instituição", "BANCO FICTICIO S.A."},
                {"Dados do pagador", null}, {"De", "Fulano De Tal Ficticio"}, {"CPF", "***.000.000-**"},
                {"Instituição", "BANCO EXEMPLO S.A."},
                {"ID/Transação", "E00000000202611051432ABCDEF01234"},
                {"Data e hora da transação", "05/11/2026 - 14:32:10"},
                {"Código de autenticação", "AAAA1111BBBB2222CCCC333"}});
        gerarComprovante(new File(pasta, "comprovante-teste-pix-recebido.pdf"), "Comprovante do Pix", new String[][]{
                {"08/11/2026 - 09:15:00", null},
                {"Valor pago", "R$\u00A0300,00"},
                {"Dados do recebedor", null}, {"Para", "Fulano De Tal Ficticio"}, {"CPF", "***.000.000-**"},
                {"Instituição", "BANCO EXEMPLO S.A."},
                {"Dados do pagador", null}, {"De", "Ciclano Exemplo"}, {"CPF", "***.111.111-**"},
                {"Instituição", "BANCO FICTICIO S.A."},
                {"ID/Transação", "E11111111202611080915ZYXWVU98765"},
                {"Data e hora da transação", "08/11/2026 - 09:15:00"}});
        gerarComprovante(new File(pasta, "comprovante-teste-boleto.pdf"), "Comprovante de Pagamento", new String[][]{
                {"10/11/2026 20:18:59", null},
                {"Valor pago", "R$ 210,50"},
                {"Código de barras", "00000.00000 00000.000000 00000.000000 0 00000000021050"},
                {"Banco", "000 - Banco Ficticio"},
                {"Data de vencimento", "14/11/2026"},
                {"Pagamento", "12/11/2026"},
                {"Nome do beneficiário", "Plano De Saude Ficticio"},
                {"Documento do beneficiário", "00.000.000/0001-00"},
                {"Nome do pagador", "Fulano De Tal Ficticio"},
                {"Forma de pagamento", "Débito em conta - Ag 0000"},
                {"Data e hora da transação", "10/11/2026 20:18:59"},
                {"Autenticação bancária", "FICT0AUT1234567890ABCD"}});

        gerarExtratoMensal(new File(pasta, "extrato-conta-teste-marco-2025.pdf"), "marco", 3, 2025, "1.850,00", new String[][]{
                {"05", "PIX RECEBIDO", "EMPRESA EXEMPLO FICTICIA LTDA", "4.800,00"},
                {"07", "PAGAMENTO DE BOLETO", "ALUGUEL EXEMPLO", "1.600,00-"},
                {"08", "PAGAMENTO DE BOLETO", "UNIMED PLANO DE SAUDE", "489,90-"},
                {"10", "COMPRA CARTAO DEB MC 09/03", "NETFLIX.COM", "55,90-"},
                {"11", "COMPRA CARTAO DEB MC 10/03", "SPOTIFY", "21,90-"},
                {"12", "COMPRA CARTAO DEB MC 11/03", "SUPERMERCADO CARREFOUR", "312,40-"},
                {"18", "PIX ENVIADO", "MERCADINHO EXEMPLO", "189,90-"},
                {"20", "COMPRA CARTAO DEB MC 19/03", "ASSAI ATACADISTA", "268,35-"},
                {"25", "TARIFA MENSALIDADE PACOTE SERVICOS", "", "39,90-"}});
        gerarExtratoMensal(new File(pasta, "extrato-conta-teste-agosto-2025.pdf"), "agosto", 8, 2025, "4.120,30", new String[][]{
                {"05", "PIX RECEBIDO", "EMPRESA EXEMPLO FICTICIA LTDA", "4.800,00"},
                {"07", "PAGAMENTO DE BOLETO", "ALUGUEL EXEMPLO", "1.600,00-"},
                {"08", "PAGAMENTO DE BOLETO", "UNIMED PLANO DE SAUDE", "489,90-"},
                {"09", "COMPRA CARTAO DEB MC 08/08", "NETFLIX.COM", "55,90-"},
                {"10", "PAGAMENTO DE BOLETO", "ENERGIA ELETRICA EXEMPLO", "245,80-"},
                {"11", "COMPRA CARTAO DEB MC 10/08", "SPOTIFY", "21,90-"},
                {"14", "COMPRA CARTAO DEB MC 13/08", "AMAZON PRIME VIDEO", "19,90-"},
                {"16", "PIX ENVIADO", "FULANO FICTICIO", "350,00-"},
                {"22", "COMPRA CARTAO DEB MC 21/08", "SUPERMERCADO CARREFOUR", "128,75-"},
                {"25", "TARIFA MENSALIDADE PACOTE SERVICOS", "", "39,90-"},
                {"28", "COMPRA CARTAO DEB MC 27/08", "IFOOD RESTAURANTE EXEMPLO", "62,40-"}});
        gerarExtratoMensal(new File(pasta, "extrato-conta-teste-dezembro-2025.pdf"), "dezembro", 12, 2025, "6.540,10", new String[][]{
                {"05", "PIX RECEBIDO", "EMPRESA EXEMPLO FICTICIA LTDA", "4.800,00"},
                {"07", "PAGAMENTO DE BOLETO", "ALUGUEL EXEMPLO", "1.600,00-"},
                {"08", "PAGAMENTO DE BOLETO", "UNIMED PLANO DE SAUDE", "489,90-"},
                {"09", "COMPRA CARTAO DEB MC 08/12", "NETFLIX.COM", "55,90-"},
                {"11", "COMPRA CARTAO DEB MC 10/12", "SPOTIFY", "21,90-"},
                {"12", "COMPRA CARTAO DEB MC 11/12", "LOJA DE PRESENTES EXEMPLO", "1.890,00-"},
                {"15", "COMPRA CARTAO DEB MC 14/12", "DISNEY PLUS", "33,90-"},
                {"18", "PIX ENVIADO", "VIAGEM FICTICIA TURISMO", "2.750,00-"},
                {"23", "COMPRA CARTAO DEB MC 22/12", "MERCADO EXEMPLO CEIA", "684,30-"},
                {"25", "TARIFA MENSALIDADE PACOTE SERVICOS", "", "39,90-"},
                {"27", "COMPRA CARTAO DEB MC 26/12", "SUPERMERCADO CARREFOUR", "215,60-"}});

        gerarExtratoMensal(new File(pasta, "extrato-conta-teste-novembro-2026.pdf"), "novembro", 11, 2026, "7.217,35", new String[][]{
                {"04", "PIX RECEBIDO", "EMPRESA EXEMPLO FICTICIA LTDA", "5.200,00"},
                {"05", "PIX ENVIADO", "FULANO FICTICIO ALUGUEL", "1.500,00-"},
                {"08", "PAGAMENTO DE BOLETO", "UNIMED PLANO DE SAUDE", "512,30-"},
                {"09", "PAGAMENTO DE BOLETO", "ENERGIA ELETRICA EXEMPLO", "312,45-"},
                {"09", "COMPRA CARTAO DEB MC 08/11", "NETFLIX.COM", "59,90-"},
                {"10", "PAGAMENTO FATURA CARTAO", "", "484,15-"},
                {"11", "COMPRA CARTAO DEB MC 10/11", "SPOTIFY", "23,90-"},
                {"13", "COMPRA CARTAO DEB MC 12/11", "FARMACIA EXEMPLO", "76,80-"},
                {"14", "COMPRA CARTAO DEB MC 13/11", "SUPERMERCADO CARREFOUR", "287,45-"},
                {"17", "PIX ENVIADO", "MERCADINHO EXEMPLO", "243,60-"},
                {"19", "COMPRA CARTAO DEB MC 18/11", "HBO MAX", "29,90-"},
                {"21", "TED RECEBIDA", "CICLANO FICTICIO", "650,00"},
                {"24", "COMPRA CARTAO DEB MC 23/11", "ASSAI ATACADISTA", "342,10-"},
                {"25", "TARIFA MENSALIDADE PACOTE SERVICOS", "", "39,90-"},
                {"27", "COMPRA CARTAO DEB MC 26/11", "POSTO DE COMBUSTIVEL EXEMPLO", "210,00-"}});
        gerarSantanderConsolidado(new File(pasta, "extrato-santander-consolidado-teste-junho-2026.pdf"));
        System.out.println("PDFs gerados em " + pasta.getAbsolutePath());
    }

    private static void gerarExtratoConta(File destino) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage p1 = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p1)) {
                float y = cabecalhoConta(cs, 1, 3);

                texto(cs, NEGRITO, 10, 40, y, "Resumo - outubro/2026"); y -= 16;
                linhaResumo(cs, y, "Saldo anterior em 30/09/2026", "3.250,40"); y -= 13;
                linhaResumo(cs, y, "Total de creditos", "6.550,00"); y -= 13;
                linhaResumo(cs, y, "Total de debitos", "2.583,05-"); y -= 13;
                linhaResumo(cs, y, "Saldo em 31/10/2026", "7.217,35"); y -= 28;

                texto(cs, NEGRITO, 10, 40, y, "Conta Corrente"); y -= 14;
                texto(cs, NEGRITO, 9, 40, y, "Movimentacao"); y -= 16;
                y = cabecalhoTabela(cs, y);

                y = mov(cs, y, "01/10", "SALDO ANTERIOR", "", "", "3.250,40");
                y = mov(cs, y, "02/10", "PIX RECEBIDO", "000123", "5.200,00", "8.450,40");
                y = continuacao(cs, y, "EMPRESA EXEMPLO FICTICIA LTDA");
                y = mov(cs, y, "03/10", "PIX ENVIADO", "000124", "1.500,00-", "6.950,40");
                y = continuacao(cs, y, "FULANO FICTICIO ALUGUEL");
                y = continuacao(cs, y, "DE: 0001.60.001234-5");
                y = mov(cs, y, "05/10", "PAGAMENTO DE BOLETO", "009876", "289,90-", "");
                y = continuacao(cs, y, "ENERGIA ELETRICA EXEMPLO");
                y = mov(cs, y, "", "COMPRA CARTAO DEB MC 04/10", "", "45,90-", "6.614,60");
                y = continuacao(cs, y, "DISNEY PLUS");
                y = mov(cs, y, "08/10", "TED RECEBIDA", "554433", "850,00", "7.464,60");
                y = continuacao(cs, y, "CICLANO FICTICIO");
                y = mov(cs, y, "10/10", "TARIFA MENSALIDADE PACOTE SERVICOS", "", "39,90-", "7.424,70");
                y = mov(cs, y, "12/10", "APLICACAO POUPANCA", "", "500,00-", "6.924,70");
                y = mov(cs, y, "15/10", "RESGATE POUPANCA", "", "200,00", "");
                y = mov(cs, y, "", "PIX ENVIADO", "000125", "120,00-", "7.004,70");
                y = continuacao(cs, y, "MERCADINHO EXEMPLO");
                y = mov(cs, y, "20/10", "IOF", "", "0,00", "7.004,70");
                y = mov(cs, y, "", "ANUIDADE DIFERENCIADA", "", "0,00", "7.004,70");

                rodape(cs, 1, 3);
            }

            PDPage p2 = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p2)) {
                float y = cabecalhoConta(cs, 2, 3);
                texto(cs, NEGRITO, 9, 40, y, "Conta Corrente - Movimentacao (continuacao)"); y -= 16;
                y = cabecalhoTabela(cs, y);

                y = mov(cs, y, "22/10", "PIX RECEBIDO", "000126", "300,00", "7.304,70");
                y = continuacao(cs, y, "BELTRANO FICTICIO");
                y = mov(cs, y, "28/10", "COMPRA CARTAO DEB MC 27/10", "", "87,35-", "7.217,35");
                y = continuacao(cs, y, "SUPERMERCADO CARREFOUR");
                y = mov(cs, y, "31/10", "SALDO EM 31/10", "", "", "7.217,35");

                rodape(cs, 2, 3);
            }

            PDPage p3 = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p3)) {
                float y = cabecalhoConta(cs, 3, 3);
                texto(cs, NEGRITO, 10, 40, y, "Poupanca"); y -= 16;
                linhaResumo(cs, y, "Saldo bruto", "1.204,32"); y -= 13;
                linhaResumo(cs, y, "Rendimento do mes", "4,32"); y -= 13;
                linhaResumo(cs, y, "Aplicacoes no periodo", "500,00"); y -= 13;
                linhaResumo(cs, y, "Resgates no periodo", "200,00"); y -= 28;
                texto(cs, NEGRITO, 10, 40, y, "Investimentos"); y -= 16;
                linhaResumo(cs, y, "CDB EXEMPLO 110% CDI", "2.000,00"); y -= 13;
                texto(cs, NORMAL, 8, 40, y - 20, "Ouvidoria e informacoes: este e um documento ficticio gerado para testes.");
                rodape(cs, 3, 3);
            }

            doc.save(destino);
        }
    }

    private static void gerarExtratoMensal(File destino, String nomeMes, int mes, int ano, String saldoAnterior,
                                           String[][] movimentos) throws IOException {
        String mm = String.format("%02d", mes);
        int ultimoDia = java.time.YearMonth.of(ano, mes).lengthOfMonth();
        try (PDDocument doc = new PDDocument()) {
            PDPage pagina = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                float y = 800;
                texto(cs, NEGRITO, 9, 40, y, "DOCUMENTO DE TESTE - DADOS FICTICIOS - SEM VALIDADE"); y -= 22;
                texto(cs, NEGRITO, 14, 40, y, "EXTRATO CONSOLIDADO INTELIGENTE"); y -= 16;
                texto(cs, NORMAL, 10, 40, y, nomeMes + "/" + ano); y -= 20;
                texto(cs, NORMAL, 9, 40, y, "Nome: FULANO DE TAL FICTICIO"); y -= 12;
                texto(cs, NORMAL, 9, 40, y, "Agencia: 0001   Conta Corrente: 01.001234-5"); y -= 12;
                texto(cs, NORMAL, 9, 40, y, "Periodo: 01/" + mm + "/" + ano + " a " + ultimoDia + "/" + mm + "/" + ano); y -= 28;

                texto(cs, NEGRITO, 10, 40, y, "Conta Corrente"); y -= 14;
                texto(cs, NEGRITO, 9, 40, y, "Movimentacao"); y -= 16;
                y = cabecalhoTabela(cs, y);

                java.math.BigDecimal saldo = valorBr(saldoAnterior);
                y = mov(cs, y, "01/" + mm, "SALDO ANTERIOR", "", "", saldoAnterior);
                int numeroDoc = 100;
                for (String[] m : movimentos) {
                    saldo = saldo.add(valorBr(m[3]));
                    y = mov(cs, y, m[0] + "/" + mm, m[1], String.format("%06d", numeroDoc++), m[3], formatarBr(saldo));
                    if (!m[2].isEmpty()) y = continuacao(cs, y, m[2]);
                }
                mov(cs, y, ultimoDia + "/" + mm, "SALDO EM " + ultimoDia + "/" + mm, "", "", formatarBr(saldo));
                rodape(cs, 1, 1);
            }
            doc.save(destino);
        }
    }

    private static void gerarSantanderConsolidado(File destino) throws IOException {
        MovimentosSantander pag2 = new MovimentosSantander("2.150,00");
        pag2.mov("05/06", "PIX RECEBIDO EMPRESA EXEMPLO LTDA", "123456", "4.800,00", false);
        pag2.mov("", "TRANSFERENCIA PARA CONTA POUPANCA", "333333", "2.500,00-", false, "PARA: 0000.60.000000-0");
        pag2.mov("06/06", "PAGAMENTO DE BOLETO OUTROS BANCOS", "-", "498,70-", true, "UNIMED PLANO DE SAUDE");
        pag2.mov("08/06", "COMPRA CARTAO DEB MC 07/06 NETFLIX.COM", "004512", "59,90-", false);
        pag2.mov("", "COMPRA CARTAO DEB MC 07/06 SPOTIFY", "004513", "23,90-", true);
        pag2.mov("10/06", "PIX ENVIADO", "-", "312,45-", false, "Carrefour Comercio e Industria Ltda");
        pag2.mov("", "RESG POUP - CENTRAL/INTERNET/APP", "222222", "300,00", true, "DE: 0000.60.000000-0");
        pag2.mov("12/06", "COMPRA CARTAO DEB MC 11/06 ASSAI ATACADISTA", "004514", "268,35-", true);
        pag2.mov("15/06", "PAGAMENTO DE BOLETO OUTROS BANCOS", "-", "245,80-", false, "ENERGIA ELETRICA EXEMPLO");
        pag2.mov("", "PIX ENVIADO Cliente Ficticio", "-", "550,00-", true);
        String saldoPag2 = formatarBr(pag2.saldo);

        MovimentosSantander pag3 = new MovimentosSantander(saldoPag2);
        pag3.mov("18/06", "COMPRA CARTAO DEB MC 17/06 DISNEY PLUS", "004515", "33,90-", false);
        pag3.mov("", "COMPRA CARTAO DEB MC 17/06 AMAZON PRIME VIDEO", "004516", "19,90-", true);
        pag3.mov("20/06", "PIX ENVIADO", "-", "89,90-", true, "Ifood Restaurante Exemplo");
        pag3.mov("24/06", "COMPRA CARTAO DEB MC 23/06 SUPERMERCADO PAO DE ACUCAR", "004517", "187,62-", true);
        pag3.mov("25/06", "TARIFA MENSALIDADE PACOTE SERVICOS", "-", "39,90-", true);
        pag3.mov("28/06", "PIX RECEBIDO", "-", "120,00", true, "Ciclano da Silva");
        String saldoFinal = formatarBr(pag3.saldo);

        MovimentosSantander poupanca = new MovimentosSantander("8.000,00");
        poupanca.mov("05/06", "TRANSFERENCIA DE CONTA CORRENTE", null, "2.500,00", true, "DE: 0000.02.000000-0");
        poupanca.mov("10/06", "RESG POUP - CENTRAL/INTERNET/APP", null, "300,00-", false, "PARA: 0000.02.000000-0");
        poupanca.mov("", "REMUNERACAO BASICA TAXA = 0,1700 %", null, "13,09", false);
        poupanca.mov("", "JUROS TAXA = 0,50 %", null, "38,50", true);
        poupanca.mov("15/06", "TRANSFERENCIA PROGRAMADA", null, "200,00", true, "DE: 0000.92.000000-0");

        List<String> pagina2 = new ArrayList<>(List.of("Resumo - junho/2026", "Nome", "CLIENTE FICTICIO",
                "(=) Saldo de Conta Corrente  em 31/05 2.150,00",
                "(=) Saldo de Conta Corrente em 30/06 " + saldoFinal,
                "Conta Corrente", "Movimentação",
                "Data Descrição Nº Documento Movimento (R$) Saldo (R$)",
                "SALDO EM 31/05 2.150,00"));
        pagina2.addAll(pag2.linhas);
        pagina2.addAll(List.of("Extrato_PF_A4_Basico - 01/01/2024", "BALP_XX_EXEMPLO.PIM -", "Pagina:  2/4"));

        List<String> pagina3 = new ArrayList<>(List.of("EXTRATO CONSOLIDADO", "junho/2026",
                "Data Descrição Nº Documento Movimento (R$) Saldo (R$)",
                "SALDO EM 15/06 " + saldoPag2));
        pagina3.addAll(pag3.linhas);
        pagina3.addAll(List.of("SALDO EM 30/06 " + saldoFinal,
                "Se você não tem Limite da Conta e a sua conta ficou com saldo devedor...",
                "Saldos por Período", "05 4.450,00 0,00 0,00 0,00 0,00 0,00 4.450,00"));

        List<String> pagina4 = new ArrayList<>(List.of("Produtos Não Vinculados à Conta Corrente", "Poupança",
                "Agência Conta Poupança", "0000 60.000000-0", "Movimentação",
                "Data Descrição Movimento (R$) Saldo (R$)", "31/05 SALDO ANTERIOR 8.000,00"));
        pagina4.addAll(poupanca.linhas);
        pagina4.add("30/06 SALDO ATUAL " + formatarBr(poupanca.saldo));

        List<List<String>> paginas = List.of(
                List.of("EXTRATO CONSOLIDADO", "junho/2026", "Prezado cliente,", "Este é um extrato FICTÍCIO para testes."),
                pagina2, pagina3, pagina4);
        try (PDDocument doc = new PDDocument()) {
            for (List<String> linhas : paginas) {
                PDPage pagina = novaPagina(doc);
                try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                    float y = 800;
                    for (String linha : linhas) {
                        texto(cs, NORMAL, 9, 40, y, linha);
                        y -= 14;
                    }
                }
            }
            doc.save(destino);
        }
    }

    private static final class MovimentosSantander {
        final List<String> linhas = new ArrayList<>();
        java.math.BigDecimal saldo;

        MovimentosSantander(String saldoInicial) {
            saldo = valorBr(saldoInicial);
        }

        void mov(String data, String descricao, String doc, String valor, boolean fimDoDia, String... nomes) {
            saldo = saldo.add(valorBr(valor));
            String inicio = data.isEmpty() ? " " : data + (doc == null ? " " : "  ");
            linhas.add(inicio + descricao + (doc == null ? "" : " " + doc) + " " + valor
                    + (fimDoDia ? " " + formatarBr(saldo) : ""));
            linhas.addAll(List.of(nomes));
        }
    }

    private static java.math.BigDecimal valorBr(String v) {
        java.math.BigDecimal numero = new java.math.BigDecimal(v.replace(".", "").replace(",", ".").replace("-", ""));
        return v.endsWith("-") ? numero.negate() : numero;
    }

    private static String formatarBr(java.math.BigDecimal valor) {
        java.text.DecimalFormat formato = new java.text.DecimalFormat("#,##0.00",
                java.text.DecimalFormatSymbols.getInstance(java.util.Locale.forLanguageTag("pt-BR")));
        String texto = formato.format(valor.abs());
        return valor.signum() < 0 ? texto + "-" : texto;
    }

    private static float cabecalhoConta(PDPageContentStream cs, int pagina, int total) throws IOException {
        float y = 800;
        texto(cs, NEGRITO, 9, 40, y, "DOCUMENTO DE TESTE - DADOS FICTICIOS - SEM VALIDADE"); y -= 22;
        texto(cs, NEGRITO, 14, 40, y, "EXTRATO CONSOLIDADO INTELIGENTE"); y -= 16;
        texto(cs, NORMAL, 10, 40, y, "outubro/2026"); y -= 20;
        texto(cs, NORMAL, 9, 40, y, "Nome: FULANO DE TAL FICTICIO"); y -= 12;
        texto(cs, NORMAL, 9, 40, y, "CPF: 123.456.789-09"); y -= 12;
        texto(cs, NORMAL, 9, 40, y, "Agencia: 0001   Conta Corrente: 01.001234-5"); y -= 12;
        texto(cs, NORMAL, 9, 40, y, "Periodo: 01/10/2026 a 31/10/2026"); y -= 24;
        return y;
    }

    private static float cabecalhoTabela(PDPageContentStream cs, float y) throws IOException {
        texto(cs, NEGRITO, 8, X_DATA, y, "Data");
        texto(cs, NEGRITO, 8, X_DESC, y, "Descricao");
        texto(cs, NEGRITO, 8, X_DOC, y, "N. Documento");
        textoDireita(cs, NEGRITO, 8, X_MOV, y, "Movimentos (R$)");
        textoDireita(cs, NEGRITO, 8, X_SALDO, y, "Saldo (R$)");
        return y - 14;
    }

    private static float mov(PDPageContentStream cs, float y, String data, String desc, String doc,
                             String valor, String saldo) throws IOException {
        texto(cs, NORMAL, 8, X_DATA, y, data);
        texto(cs, NORMAL, 8, X_DESC, y, desc);
        texto(cs, NORMAL, 8, X_DOC, y, doc);
        textoDireita(cs, NORMAL, 8, X_MOV, y, valor);
        textoDireita(cs, NORMAL, 8, X_SALDO, y, saldo);
        return y - 12;
    }

    private static float continuacao(PDPageContentStream cs, float y, String desc) throws IOException {
        texto(cs, NORMAL, 8, X_DESC, y, desc);
        return y - 12;
    }

    private static void linhaResumo(PDPageContentStream cs, float y, String rotulo, String valor) throws IOException {
        texto(cs, NORMAL, 9, 40, y, rotulo);
        textoDireita(cs, NORMAL, 9, 300, y, valor);
    }

    private static void rodape(PDPageContentStream cs, int pagina, int total) throws IOException {
        texto(cs, NORMAL, 7, 40, 30, "Documento ficticio para testes do Organizador");
        textoDireita(cs, NORMAL, 7, X_SALDO, 30, "Pagina " + pagina + "/" + total);
    }

    private static void gerarFaturaCartao(File destino) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage p = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p)) {
                float y = 800;
                texto(cs, NEGRITO, 9, 40, y, "DOCUMENTO DE TESTE - DADOS FICTICIOS - SEM VALIDADE"); y -= 22;
                texto(cs, NEGRITO, 14, 40, y, "Fatura do Cartao de Credito"); y -= 18;
                texto(cs, NORMAL, 9, 40, y, "Titular: FULANO DE TAL FICTICIO   Cartao final 1234"); y -= 12;
                texto(cs, NORMAL, 9, 40, y, "Vencimento 10/11/2026"); y -= 12;
                texto(cs, NORMAL, 9, 40, y, "Total a pagar R$ 484,15"); y -= 26;

                texto(cs, NEGRITO, 10, 40, y, "Resumo da fatura"); y -= 16;
                linhaResumo(cs, y, "Saldo anterior", "980,00"); y -= 13;
                linhaResumo(cs, y, "Pagamento e demais creditos", "980,00-"); y -= 13;
                linhaResumo(cs, y, "Total de despesas", "484,15"); y -= 28;

                texto(cs, NEGRITO, 10, 40, y, "Pagamento e Demais Creditos"); y -= 14;
                y = lancamento(cs, y, "15/10", "DEB AUTOM DE FATURA EM C/", "980,00-"); y -= 14;

                texto(cs, NEGRITO, 10, 40, y, "Despesas"); y -= 14;
                y = lancamento(cs, y, "02/10", "IFOOD *RESTAURANTE EXEMPLO", "54,90");
                y = lancamento(cs, y, "05/10", "UBER *TRIP", "23,45");
                y = lancamento(cs, y, "07/10", "NETFLIX.COM", "55,90");
                linhaResumo(cs, y, "Total de despesas no periodo", "134,25"); y -= 26;

                texto(cs, NEGRITO, 10, 40, y, "Parcelamentos"); y -= 14;
                y = lancamento(cs, y, "18/09", "MERCADO EXEMPLO 03/10", "199,90");
                y = lancamento(cs, y, "15/12", "LOJA FICTICIA 02/06", "150,00");
                linhaResumo(cs, y, "Total de parcelamentos", "349,90");

                texto(cs, NORMAL, 7, 40, 30, "Documento ficticio para testes do Organizador");
            }
            doc.save(destino);
        }
    }

    private static void gerarFaturaCartaoCasosChatos(File destino) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage p = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p)) {
                float y = 800;
                texto(cs, NEGRITO, 9, 40, y, "DOCUMENTO DE TESTE - DADOS FICTICIOS - SEM VALIDADE"); y -= 22;
                texto(cs, NEGRITO, 14, 40, y, "Fatura do Cartao de Credito"); y -= 18;
                texto(cs, NORMAL, 9, 40, y, "Titular: FULANO DE TAL FICTICIO   Cartao final 1234"); y -= 12;
                texto(cs, NORMAL, 9, 40, y, "Vencimento 10/12/2026"); y -= 12;
                texto(cs, NORMAL, 9, 40, y, "Total a pagar R$ 156,55"); y -= 26;

                texto(cs, NEGRITO, 10, 40, y, "Pagamento e Demais Creditos"); y -= 14;
                y = lancamento(cs, y, "10/11", "PAGAMENTO EFETUADO", "484,15-");
                y = lancamento(cs, y, "08/11", "ESTORNO LOJA ONLINE EXEMPLO", "89,90-");
                y = lancamento(cs, y, "12/11", "AJUSTE LOJA FICTICIA", "30,00-");
                y = lancamento(cs, y, "14/11", "DEVOLUCAO MERCADO EXEMPLO", "15,00"); y -= 14;

                texto(cs, NEGRITO, 10, 40, y, "Despesas"); y -= 14;
                y = lancamento(cs, y, "03/11", "LOJA ONLINE EXEMPLO", "89,90");
                y = lancamento(cs, y, "05/11", "APP STREAMING INTERNACIONAL", "40,00");
                y = lancamento(cs, y, "05/11", "IOF COMPRA INTERNACIONAL", "1,74");
                y = lancamento(cs, y, "20/08", "CURSO FICTICIO 04/12", "120,00"); y -= 14;

                texto(cs, NEGRITO, 10, 40, y, "Tarifas e encargos"); y -= 14;
                y = lancamento(cs, y, "", "IOF TRANSACOES EXTERIOR", "0,61");
                y = lancamento(cs, y, "", "ANUIDADE CARTAO CREDITO", "35,00");
                y = lancamento(cs, y, "", "ANUIDADE DIFERENCIADA", "0,00");
                y = lancamento(cs, y, "", "ENCARGOS DE ATRASO", "4,20");
                linhaResumo(cs, y, "Total de tarifas e encargos", "39,81"); y -= 26;

                texto(cs, NEGRITO, 10, 40, y, "Informacoes"); y -= 14;
                linhaResumo(cs, y, "Juros do rotativo", "14,90");

                texto(cs, NORMAL, 7, 40, 30, "Documento ficticio para testes do Organizador");
            }
            doc.save(destino);
        }
    }

    private static void gerarComprovante(File destino, String titulo, String[][] campos) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage p = novaPagina(doc);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p)) {
                float y = 800;
                texto(cs, NEGRITO, 14, 40, y, titulo); y -= 18;
                for (String[] campo : campos) {
                    texto(cs, campo[1] == null ? NEGRITO : NORMAL, 9, 40, y, campo[0]); y -= 12;
                    if (campo[1] != null) { texto(cs, NEGRITO, 10, 40, y, campo[1]); y -= 16; }
                }
                texto(cs, NORMAL, 7, 40, 30, "Documento ficticio para testes do Organizador");
            }
            doc.save(destino);
        }
    }

    private static float lancamento(PDPageContentStream cs, float y, String data, String desc, String valor) throws IOException {
        texto(cs, NORMAL, 8, 40, y, data);
        texto(cs, NORMAL, 8, 82, y, desc);
        textoDireita(cs, NORMAL, 8, 400, y, valor);
        return y - 12;
    }

    private static PDPage novaPagina(PDDocument doc) {
        PDPage pagina = new PDPage(PDRectangle.A4);
        doc.addPage(pagina);
        return pagina;
    }

    private static void texto(PDPageContentStream cs, PDFont fonte, float tamanho, float x, float y, String s) throws IOException {
        if (s == null || s.isEmpty()) return;
        cs.beginText();
        cs.setFont(fonte, tamanho);
        cs.newLineAtOffset(x, y);
        cs.showText(s);
        cs.endText();
    }

    private static void textoDireita(PDPageContentStream cs, PDFont fonte, float tamanho, float xDireita, float y, String s) throws IOException {
        if (s == null || s.isEmpty()) return;
        float largura = fonte.getStringWidth(s) / 1000 * tamanho;
        texto(cs, fonte, tamanho, xDireita - largura, y, s);
    }
}
