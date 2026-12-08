package com.dashboard.finance_api.dto;

import java.time.Instant;
import java.time.LocalDate;

public record ImportacaoResumo(Long id, String nomeArquivo, String tipo, Instant criadaEm, long quantidadeTransacoes,
                               LocalDate inicio, LocalDate fim, long linhasDeCartao) {
}
