package com.dashboard.finance_api.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.dto.RelatorioAnual;
import com.dashboard.finance_api.entity.Transacoes;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Mesmo arquivo do front/testes/totais.test.mjs: se um lado mudar a regra, um dos dois testes quebra.
class TotaisIguaisAoFrontTest {

    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    @Test
    void relatorioDaOsMesmosTotaisQueATela() throws IOException {
        JsonNode dados;
        try (InputStream arquivo = getClass().getResourceAsStream("/regras/totais-ficticios.json")) {
            dados = JSON.readTree(arquivo);
        }
        List<Transacoes> transacoes = new ArrayList<>();
        for (JsonNode t : dados.get("transacoes")) transacoes.add(JSON.treeToValue(t, Transacoes.class));

        RelatorioAnualService service = new RelatorioAnualService();
        ReflectionTestUtils.setField(service, "mensagens", Textos.mensagens());
        RelatorioAnual relatorio = service.montar(transacoes, dados.get("ano").asInt(), YearMonth.of(2026, 12));

        JsonNode esperado = dados.get("esperado");
        Map<String, String> meses = new LinkedHashMap<>();
        for (RelatorioAnual.Mes mes : relatorio.meses()) {
            meses.put(mes.mes().toString(), texto(mes.entrou()) + " / " + texto(mes.saiu()));
        }
        Map<String, String> mesesEsperados = new LinkedHashMap<>();
        esperado.get("meses").properties().forEach(e -> mesesEsperados.put(e.getKey(),
                texto(e.getValue().get("entrou").decimalValue()) + " / " + texto(e.getValue().get("saiu").decimalValue())));
        assertThat(meses).as("entrou / saiu de cada mês").isEqualTo(mesesEsperados);

        assertThat(texto(relatorio.entrou())).isEqualTo(texto(esperado.get("entrou").decimalValue()));
        assertThat(texto(relatorio.saiu())).isEqualTo(texto(esperado.get("saiu").decimalValue()));

        List<String> categorias = relatorio.categorias().stream().map(c -> c.nome() + " " + texto(c.total())).toList();
        List<String> categoriasEsperadas = new ArrayList<>();
        esperado.get("categorias").forEach(c -> categoriasEsperadas.add(c.get("nome").asText() + " " + texto(c.get("total").decimalValue())));
        assertThat(categorias).as("gastos por categoria, na ordem").isEqualTo(categoriasEsperadas);
    }

    private static String texto(BigDecimal valor) {
        return valor.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
