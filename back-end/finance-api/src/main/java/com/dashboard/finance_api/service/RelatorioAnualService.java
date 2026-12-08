package com.dashboard.finance_api.service;

import com.dashboard.finance_api.dto.RelatorioAnual;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.repository.TransacoesRepository;
import com.dashboard.finance_api.util.ErroNegocio;
import com.dashboard.finance_api.util.Mensagens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Mesmas regras de front/js/global.js e resumo.js: mudou lá, muda aqui, senão PDF e Dashboard divergem.
@Service
public class RelatorioAnualService {

    // Limites de palavra à mão: o \b do Java se comporta diferente do JavaScript perto de letras acentuadas.
    private static final Pattern FATURA = Pattern.compile("(?<![A-Za-z0-9_])FATURA(?![A-Za-z0-9_])");
    private static final Pattern CARTAO_DE_CREDITO = Pattern.compile("CART[AÃ]O\\s+(DE\\s+)?CR[EÉ]D");

    @Autowired
    private TransacoesRepository transacoesRepository;

    @Autowired
    private Mensagens mensagens;

    public RelatorioAnual montar(Usuario usuario, int ano) {
        int anoAtual = LocalDate.now().getYear();
        if (ano < 1900 || ano > anoAtual) {
            throw new ErroNegocio("relatorio.ano.invalido");
        }
        List<Transacoes> doAno = transacoesRepository.findByUsuarioAndDataGastoBetweenOrderByDataGastoAscIdAsc(
                usuario, LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31));
        if (doAno.isEmpty()) {
            throw new ErroNegocio("relatorio.sem.dados", String.valueOf(ano));
        }
        return montar(doAno, ano, YearMonth.now(), new HashSet<>(transacoesRepository.comprasReembolsadas(usuario)), null);
    }

    public RelatorioAnual montarMensal(Usuario usuario, int ano, int mes) {
        YearMonth hoje = YearMonth.now();
        if (ano < 1900 || mes < 1 || mes > 12 || YearMonth.of(ano, mes).isAfter(hoje)) {
            throw new ErroNegocio("relatorio.mes.invalido");
        }
        YearMonth alvo = YearMonth.of(ano, mes);
        List<Transacoes> doMes = transacoesRepository.findByUsuarioAndDataGastoBetweenOrderByDataGastoAscIdAsc(
                usuario, alvo.atDay(1), alvo.atEndOfMonth());
        if (doMes.isEmpty()) {
            throw new ErroNegocio("relatorio.sem.dados", rotuloDoMes(alvo));
        }
        return montar(doMes, ano, hoje, new HashSet<>(transacoesRepository.comprasReembolsadas(usuario)), alvo);
    }

    private static String rotuloDoMes(YearMonth mes) {
        return String.format("%02d/%d", mes.getMonthValue(), mes.getYear());
    }

    RelatorioAnual montar(List<Transacoes> todasDoAno, int ano, YearMonth hoje) {
        return montar(todasDoAno, ano, hoje, reembolsadasDaLista(todasDoAno), null);
    }

    RelatorioAnual montarMes(List<Transacoes> doMes, YearMonth mes) {
        return montar(doMes, mes.getYear(), mes, reembolsadasDaLista(doMes), mes);
    }

    RelatorioAnual montar(List<Transacoes> todasDoAno, int ano, YearMonth hoje, Set<Long> reembolsadas) {
        return montar(todasDoAno, ano, hoje, reembolsadas, null);
    }

    private static Set<Long> reembolsadasDaLista(List<Transacoes> lista) {
        return lista.stream().map(Transacoes::getEstornoDe).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    RelatorioAnual montar(List<Transacoes> todasDoAno, int ano, YearMonth hoje, Set<Long> reembolsadas, YearMonth mesUnico) {
        List<Transacoes> doAno = todasDoAno.stream()
                .filter(t -> t.getPagamentoId() == null && t.getEstornoDe() == null && !reembolsadas.contains(t.getId()))
                .filter(t -> mesUnico == null || YearMonth.from(t.getDataGasto()).equals(mesUnico))
                .toList();
        if (doAno.isEmpty()) {
            throw new ErroNegocio("relatorio.sem.dados", mesUnico != null ? rotuloDoMes(mesUnico) : String.valueOf(ano));
        }
        // Antes do filtro acima, como no front: compra reembolsada ou ligada também prova que a fatura foi importada.
        Set<YearMonth> mesesComFatura = todasDoAno.stream()
                .filter(t -> t.getTipoOrigem() == TipoOrigem.CARTAO_CREDITO && t.getStatus() != StatusTransacao.PENDENTE)
                .map(t -> YearMonth.from(t.getDataGasto()))
                .collect(Collectors.toSet());

        Map<YearMonth, List<RelatorioAnual.Linha>> porMes = new LinkedHashMap<>();
        for (YearMonth mes : mesUnico != null ? List.of(mesUnico) : mesesDoRelatorio(doAno, ano, hoje)) {
            porMes.put(mes, new ArrayList<>());
        }
        for (Transacoes t : doAno) {
            boolean pendente = t.getStatus() == StatusTransacao.PENDENTE;
            boolean faturaRepetida = ehPagamentoDeFaturaNaConta(t) && mesesComFatura.contains(YearMonth.from(t.getDataGasto()));
            porMes.get(YearMonth.from(t.getDataGasto()))
                    .add(new RelatorioAnual.Linha(t, pendente, faturaRepetida, ehEstornoDeCartao(t)));
        }

        List<RelatorioAnual.Mes> meses = new ArrayList<>();
        BigDecimal entrouNoAno = BigDecimal.ZERO;
        BigDecimal saiuNoAno = BigDecimal.ZERO;
        Map<Long, BigDecimal> porCategoria = new LinkedHashMap<>();
        Map<Long, BigDecimal> ganhosPorCategoria = new LinkedHashMap<>();
        Map<Long, String> nomesDasCategorias = new LinkedHashMap<>();
        for (Map.Entry<YearMonth, List<RelatorioAnual.Linha>> entrada : porMes.entrySet()) {
            BigDecimal entrou = BigDecimal.ZERO;
            BigDecimal saiu = BigDecimal.ZERO;
            for (RelatorioAnual.Linha linha : entrada.getValue()) {
                if (!linha.somada()) continue;
                Transacoes t = linha.transacao();
                if (ehSaida(t)) {
                    BigDecimal gasto = valorDoGasto(t);
                    saiu = saiu.add(gasto);
                    porCategoria.merge(idDaCategoria(t, nomesDasCategorias), gasto, BigDecimal::add);
                } else {
                    entrou = entrou.add(t.getAmount());
                    ganhosPorCategoria.merge(idDaCategoria(t, nomesDasCategorias), t.getAmount(), BigDecimal::add);
                }
            }
            entrouNoAno = entrouNoAno.add(entrou);
            saiuNoAno = saiuNoAno.add(saiu);
            meses.add(new RelatorioAnual.Mes(entrada.getKey(), entrou, saiu, entrada.getValue()));
        }

        List<RelatorioAnual.Categoria> categorias = ordenadas(porCategoria, nomesDasCategorias);
        List<RelatorioAnual.Categoria> ganhos = ordenadas(ganhosPorCategoria, nomesDasCategorias);

        List<RelatorioAnual.Linha> todas = meses.stream().flatMap(m -> m.linhas().stream()).toList();
        List<RelatorioAnual.Linha> foraDoExtrato = todas.stream()
                .filter(l -> l.somada() && ehForaDoExtrato(l.transacao()))
                .toList();
        return new RelatorioAnual(ano, entrouNoAno, saiuNoAno, meses, categorias, ganhos,
                todas.stream().anyMatch(RelatorioAnual.Linha::pendente),
                todas.stream().anyMatch(RelatorioAnual.Linha::faturaRepetida),
                mesUnico, foraDoExtrato);
    }

    private Long idDaCategoria(Transacoes t, Map<Long, String> nomes) {
        Long id = t.getCategoria() != null ? t.getCategoria().getId() : null;
        nomes.putIfAbsent(id, t.getCategoria() != null ? t.getCategoria().getNomeCategoria() : mensagens.get("relatorio.sem.categoria"));
        return id;
    }

    private static List<RelatorioAnual.Categoria> ordenadas(Map<Long, BigDecimal> totais, Map<Long, String> nomes) {
        return totais.entrySet().stream()
                .filter(e -> e.getValue().compareTo(new BigDecimal("0.005")) > 0)
                .map(e -> new RelatorioAnual.Categoria(nomes.get(e.getKey()), e.getValue()))
                .sorted(Comparator.comparing(RelatorioAnual.Categoria::total).reversed())
                .toList();
    }

    static boolean ehForaDoExtrato(Transacoes t) {
        if (t.getImportacao() == null) return true;
        String tipo = t.getImportacao().getTipo();
        return !"EXTRATO_PDF".equals(tipo);
    }

    static List<YearMonth> mesesDoRelatorio(List<Transacoes> doAno, int ano, YearMonth hoje) {
        int ultimo = ano == hoje.getYear() ? hoje.getMonthValue() : 12;
        for (Transacoes t : doAno) {
            ultimo = Math.max(ultimo, t.getDataGasto().getMonthValue());
        }
        List<YearMonth> meses = new ArrayList<>();
        for (int m = 1; m <= ultimo; m++) {
            meses.add(YearMonth.of(ano, m));
        }
        return meses;
    }

    static boolean ehEstornoDeCartao(Transacoes t) {
        return t.getTipoOrigem() == TipoOrigem.CARTAO_CREDITO && t.getTipoTransacao() == TipoTransacao.ENTRADA;
    }

    static boolean ehSaida(Transacoes t) {
        return t.getTipoTransacao() == TipoTransacao.SAIDA || ehEstornoDeCartao(t);
    }

    static BigDecimal valorDoGasto(Transacoes t) {
        return ehEstornoDeCartao(t) ? t.getAmount().negate() : t.getAmount();
    }

    static boolean ehPagamentoDeFaturaNaConta(Transacoes t) {
        if (t.getTipoOrigem() == TipoOrigem.CARTAO_CREDITO || t.getTipoTransacao() != TipoTransacao.SAIDA) return false;
        String descricao = t.getDescricao() == null ? "" : t.getDescricao().toUpperCase(Locale.ROOT);
        return FATURA.matcher(descricao).find() || CARTAO_DE_CREDITO.matcher(descricao).find();
    }
}
