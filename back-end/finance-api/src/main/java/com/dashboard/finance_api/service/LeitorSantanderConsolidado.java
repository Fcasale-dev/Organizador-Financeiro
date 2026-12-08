package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.util.ErroNegocio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// O texto chega como o PDFTextStripper com setSortByPosition(true) entrega, por exemplo:
//     03/08  PIX RECEBIDO FULANO DE TAL 110369 220,00
//      PIX ENVIADO - 220,00-                     <- "-" no lugar do nº do documento; "-" no fim = saída
//     Clinica Exemplo Ltda                       <- nome, vai para a descrição
//      RESG POUP - CENTRAL/INTERNET/APP 262052 139,00
//     DE: 0000.00.000000-0                       <- conta de origem/destino: descartada
//
// Só o vai e volta conta <-> poupança fica de fora; a conferência usa todos os movimentos e, se o saldo não fechar, nada é importado.
final class LeitorSantanderConsolidado {

    private LeitorSantanderConsolidado() {
    }

    private static final String VALOR = "\\d{1,3}(?:\\.\\d{3})*,\\d{2}";

    // Conta corrente: [data] descrição  nº documento (ou "-")  valor[-]  [saldo[-]]
    private static final Pattern MOVIMENTO_CONTA = Pattern.compile(
            "^(?:(\\d{2}/\\d{2})\\s+)?(.+?)\\s+(?:\\d{5,6}|-)\\s+(" + VALOR + ")(-?)(?:\\s+" + VALOR + "-?)?\\s*$");

    // Poupança: [data] descrição  valor[-]  [saldo]   (não tem nº de documento)
    private static final Pattern MOVIMENTO_POUPANCA = Pattern.compile(
            "^(?:(\\d{2}/\\d{2})\\s+)?(.+?)\\s+(" + VALOR + ")(-?)(?:\\s+" + VALOR + "-?)?\\s*$");

    private static final Pattern SALDO_CONTA_RESUMO = Pattern.compile(
            "\\(=\\)\\s*Saldo de Conta Corrente\\s+em\\s+\\d{2}/\\d{2}\\s+(" + VALOR + ")(-?)");

    private static final Pattern RUIDO = Pattern.compile(
            "(?i)^(EXTRATO CONSOLIDADO|Extrato_PF_|BALP_|Pagina:|Página:|Data Descri|SALDO EM \\d{2}/\\d{2}|"
                    + "(janeiro|fevereiro|março|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro)/\\d{4}).*");

    private static final Pattern CONTA_ORIGEM_DESTINO = Pattern.compile("(?i)^(DE|PARA):\\s*\\S.*");

    static boolean reconhece(String texto) {
        return texto.contains("EXTRATO CONSOLIDADO") && texto.contains("Nº Documento Movimento (R$)");
    }

    private static final class Movimento {
        final LocalDate data;
        final StringBuilder descricao;
        final BigDecimal valor;
        int linhasDeNome = 0;

        Movimento(LocalDate data, String descricao, BigDecimal valor) {
            this.data = data;
            this.descricao = new StringBuilder(descricao);
            this.valor = valor;
        }

        String descricao() {
            return descricao.toString().replaceAll("\\s+", " ").trim();
        }
    }

    static List<Transacoes> ler(String texto, YearMonth referencia, Usuario usuario) {
        List<String> linhas = texto.lines().map(String::trim).filter(l -> !l.isEmpty()).toList();

        List<Movimento> conta = lerConta(linhas, referencia);
        conferirConta(texto, conta);

        List<Movimento> poupanca = lerPoupanca(linhas, referencia);
        Set<Movimento> entreContaEPoupanca = paresEntreContaEPoupanca(conta, poupanca);

        List<Transacoes> lista = new ArrayList<>();
        for (Movimento m : conta) {
            String desc = m.descricao().toUpperCase();
            if (entreContaEPoupanca.contains(m) || desc.startsWith("RESG POUP") || desc.contains("TRANSFERENCIA PARA CONTA POUPANCA")) continue;
            lista.add(transacao(usuario, m.data, m.descricao(), m.valor, origemPeloTexto(m.descricao())));
        }

        Map<LocalDate, BigDecimal> rendimentoPorDia = new LinkedHashMap<>();
        for (Movimento m : poupanca) {
            String desc = m.descricao().toUpperCase();
            if (entreContaEPoupanca.contains(m) || desc.startsWith("RESG POUP") || desc.startsWith("TRANSFERENCIA DE CONTA CORRENTE")) continue;
            if (desc.startsWith("REMUNERACAO") || desc.startsWith("JUROS")) {
                rendimentoPorDia.merge(m.data, m.valor, BigDecimal::add);
                continue;
            }
            lista.add(transacao(usuario, m.data, "POUPANÇA - " + m.descricao(), m.valor, TipoOrigem.CONTA_BANCARIA));
        }
        rendimentoPorDia.forEach((dia, valor) -> {
            if (valor.signum() != 0) {
                lista.add(transacao(usuario, dia, "POUPANÇA - RENDIMENTO (JUROS + REMUNERAÇÃO)", valor, TipoOrigem.CONTA_BANCARIA));
            }
        });
        return lista;
    }

    // Resgate e aplicação saem de um lado e entram no outro no mesmo dia; o nome muda conforme o canal (app, agência, automático).
    private static Set<Movimento> paresEntreContaEPoupanca(List<Movimento> conta, List<Movimento> poupanca) {
        Set<Movimento> pares = new HashSet<>();
        for (Movimento c : conta) {
            for (Movimento p : poupanca) {
                if (!pares.contains(p) && p.data.equals(c.data) && p.valor.compareTo(c.valor.negate()) == 0) {
                    pares.add(c);
                    pares.add(p);
                    break;
                }
            }
        }
        return pares;
    }

    private static List<Movimento> lerConta(List<String> linhas, YearMonth referencia) {
        List<Movimento> lista = new ArrayList<>();
        int inicio = indiceDe(linhas, l -> l.startsWith("Data Descri") && l.contains("Documento"), 0);
        if (inicio < 0) throw new ErroNegocio("erro.ler.extrato");

        LocalDate ultimaData = null;
        Movimento ultimo = null;
        for (int i = inicio + 1; i < linhas.size(); i++) {
            String linha = linhas.get(i);
            if (linha.startsWith("Se você não tem Limite") || linha.startsWith("Saldos por Per")
                    || linha.startsWith("Produtos Não Vinculados")) break;
            if (RUIDO.matcher(linha).matches()) {
                ultimo = null;
                continue;
            }

            Matcher m = MOVIMENTO_CONTA.matcher(linha);
            if (m.matches()) {
                if (m.group(1) != null) ultimaData = montarData(m.group(1), referencia);
                if (ultimaData == null) continue;
                ultimo = new Movimento(ultimaData, m.group(2), valor(m.group(3), m.group(4)));
                lista.add(ultimo);
                continue;
            }
            if (ultimo != null && !CONTA_ORIGEM_DESTINO.matcher(linha).matches() && ultimo.linhasDeNome < 2) {
                ultimo.descricao.append(' ').append(linha);
                ultimo.linhasDeNome++;
            }
        }
        return lista;
    }

    private static void conferirConta(String texto, List<Movimento> conta) {
        Matcher m = SALDO_CONTA_RESUMO.matcher(texto);
        List<BigDecimal> saldos = new ArrayList<>();
        while (m.find() && saldos.size() < 2) saldos.add(valor(m.group(1), m.group(2)));
        if (saldos.size() < 2) throw new ErroNegocio("erro.extrato.saldo.nao.bate", "conta corrente");
        conferir(saldos.get(0), conta, saldos.get(1), "conta corrente");
    }

    private static List<Movimento> lerPoupanca(List<String> linhas, YearMonth referencia) {
        int secao = indiceDe(linhas, l -> l.contains("Conta Poupança"), 0);
        if (secao < 0) return List.of();
        int inicio = indiceDe(linhas, l -> l.startsWith("Data Descri") && !l.contains("Documento"), secao);
        if (inicio < 0) return List.of();

        List<Movimento> lista = new ArrayList<>();
        BigDecimal saldoAnterior = null;
        BigDecimal saldoAtual = null;
        LocalDate ultimaData = null;
        for (int i = inicio + 1; i < linhas.size(); i++) {
            String linha = linhas.get(i);
            if (RUIDO.matcher(linha).matches() || CONTA_ORIGEM_DESTINO.matcher(linha).matches()) continue;

            Matcher m = MOVIMENTO_POUPANCA.matcher(linha);
            if (!m.matches()) continue;
            if (m.group(1) != null) ultimaData = montarData(m.group(1), referencia);
            String descricao = m.group(2).trim();
            BigDecimal valor = valor(m.group(3), m.group(4));
            String desc = descricao.toUpperCase();
            if (desc.startsWith("SALDO ANTERIOR")) {
                saldoAnterior = valor;
                continue;
            }
            if (desc.startsWith("SALDO ATUAL")) {
                saldoAtual = valor;
                break;
            }
            if (ultimaData == null) continue;
            lista.add(new Movimento(ultimaData, descricao, valor));
        }
        if (saldoAnterior == null || saldoAtual == null) throw new ErroNegocio("erro.extrato.saldo.nao.bate", "poupança");
        conferir(saldoAnterior, lista, saldoAtual, "poupança");
        return lista;
    }

    private static void conferir(BigDecimal saldoInicial, List<Movimento> movimentos, BigDecimal saldoFinal, String conta) {
        BigDecimal soma = movimentos.stream().map(mv -> mv.valor).reduce(saldoInicial, BigDecimal::add);
        if (soma.compareTo(saldoFinal) != 0) {
            System.err.println("Extrato Santander: soma da " + conta + " não bate com o saldo do banco");
            throw new ErroNegocio("erro.extrato.saldo.nao.bate", conta);
        }
    }

    private static Transacoes transacao(Usuario usuario, LocalDate data, String descricao, BigDecimal valor, TipoOrigem origem) {
        Transacoes t = new Transacoes();
        t.setUsuario(usuario);
        t.setDataGasto(data);
        t.setDescricao(descricao);
        t.setAmount(valor.abs());
        t.setTipoTransacao(valor.signum() < 0 ? TipoTransacao.SAIDA : TipoTransacao.ENTRADA);
        t.setTipoOrigem(origem);
        return t;
    }

    private static TipoOrigem origemPeloTexto(String descricao) {
        String desc = descricao.toUpperCase();
        if (desc.contains("PIX")) return TipoOrigem.PIX;
        if (desc.contains("BOLETO") || desc.contains("TITULO") || desc.contains("TÍTULO")) return TipoOrigem.BOLETO;
        return TipoOrigem.CONTA_BANCARIA;
    }

    private static BigDecimal valor(String numero, String sinal) {
        BigDecimal v = new BigDecimal(numero.replace(".", "").replace(",", "."));
        return "-".equals(sinal) ? v.negate() : v;
    }

    private static LocalDate montarData(String ddmm, YearMonth referencia) {
        int dia = Integer.parseInt(ddmm.substring(0, 2));
        int mes = Integer.parseInt(ddmm.substring(3, 5));
        int ano = referencia == null ? LocalDate.now().getYear()
                : mes > referencia.getMonthValue() ? referencia.getYear() - 1 : referencia.getYear();
        return LocalDate.of(ano, mes, dia);
    }

    private static int indiceDe(List<String> linhas, java.util.function.Predicate<String> teste, int aPartirDe) {
        for (int i = aPartirDe; i < linhas.size(); i++) {
            if (teste.test(linhas.get(i))) return i;
        }
        return -1;
    }
}
