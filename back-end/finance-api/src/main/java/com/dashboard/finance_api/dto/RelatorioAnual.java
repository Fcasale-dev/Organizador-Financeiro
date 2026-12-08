package com.dashboard.finance_api.dto;

import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.TipoTransacao;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

public record RelatorioAnual(
        int ano,
        BigDecimal entrou,
        BigDecimal saiu,
        List<Mes> meses,
        List<Categoria> categorias,
        List<Categoria> ganhos,
        boolean temPendentes,
        boolean temNaoSomadas,
        YearMonth mesUnico,
        List<Linha> foraDoExtrato) {

    public BigDecimal saldo() {
        return entrou.subtract(saiu);
    }

    public boolean mensal() {
        return mesUnico != null;
    }

    public BigDecimal foraDoExtratoEntrou() {
        return foraDoExtrato.stream().filter(l -> l.transacao().getTipoTransacao() == TipoTransacao.ENTRADA)
                .map(l -> l.transacao().getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal foraDoExtratoSaiu() {
        return foraDoExtrato.stream().filter(l -> l.transacao().getTipoTransacao() != TipoTransacao.ENTRADA)
                .map(l -> l.transacao().getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public record Mes(YearMonth mes, BigDecimal entrou, BigDecimal saiu, List<Linha> linhas) {
        public BigDecimal saldo() {
            return entrou.subtract(saiu);
        }
    }

    public record Linha(Transacoes transacao, boolean pendente, boolean faturaRepetida, boolean estorno) {
        public boolean somada() {
            return !pendente && !faturaRepetida;
        }
    }

    public record Categoria(String nome, BigDecimal total) {
    }
}
