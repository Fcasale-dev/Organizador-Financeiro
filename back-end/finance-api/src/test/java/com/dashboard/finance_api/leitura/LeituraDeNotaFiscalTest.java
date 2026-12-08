package com.dashboard.finance_api.leitura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.service.ConsultaCnpjService;
import com.dashboard.finance_api.service.GeminiClient;
import com.dashboard.finance_api.service.ProcessamentoService;
import com.dashboard.finance_api.util.ErroNegocio;
import com.fasterxml.jackson.databind.ObjectMapper;

// Gemini simulado: cada teste diz o que a IA "respondeu" e confere o que o app faz com isso.
class LeituraDeNotaFiscalTest {

    private static final byte[] FOTO = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final ObjectMapper JSON = new ObjectMapper();

    private ProcessamentoService processamento;
    private GeminiClient ia;
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void preparar() {
        processamento = new ProcessamentoService();
        ia = mock(GeminiClient.class);
        ReflectionTestUtils.setField(processamento, "mensagens", Textos.mensagens());
        ReflectionTestUtils.setField(processamento, "gemini", ia);
        ReflectionTestUtils.setField(processamento, "consultaCnpj", mock(ConsultaCnpjService.class));
    }

    private Transacoes lerComResposta(String respostaDaIa) throws Exception {
        when(ia.extrairJson(any(), anyString())).thenReturn(JSON.readTree(respostaDaIa));
        return processamento.lerNotaFiscal(new MockMultipartFile("file", "nota.png", "image/png", FOTO), usuario);
    }

    private void esperaErro(String respostaDaIa, String chave) {
        assertThatThrownBy(() -> lerComResposta(respostaDaIa))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo(chave);
    }

    @Test
    void notaLegivelViraTransacaoPendente() throws Exception {
        Transacoes t = lerComResposta("""
                {"ehNotaFiscal": true, "nomeEstabelecimento": "PADARIA FICTICIA", "cnpj": null,
                 "valorTotal": 45.90, "data": "2025-03-07", "chaveAcesso": null}""");
        assertThat(t.getDescricao()).isEqualTo("PADARIA FICTICIA");
        assertThat(t.getAmount()).isEqualByComparingTo("45.90");
        assertThat(t.getDataGasto()).isEqualTo(LocalDate.of(2025, 3, 7));
        assertThat(t.getTipoOrigem()).isEqualTo(TipoOrigem.NOTA_FISCAL);
        assertThat(t.getStatus()).isEqualTo(StatusTransacao.PENDENTE);
    }

    @Test
    void valorQueAIaMandaComoTextoBrasileiroTambemServe() throws Exception {
        Transacoes t = lerComResposta("""
                {"ehNotaFiscal": true, "nomeEstabelecimento": "MERCADO FICTICIO",
                 "valorTotal": "R$ 1.234,56", "data": "2025-03-07"}""");
        assertThat(t.getAmount()).isEqualByComparingTo("1234.56");
    }

    @Test
    void fotoQueNaoENotaERecusada() {
        esperaErro("""
                {"ehNotaFiscal": false, "nomeEstabelecimento": null, "valorTotal": null, "data": null}""",
                "erro.nao.e.nota");
    }

    @Test
    void semResponderSeENotaContaComoNaoSendo() {
        esperaErro("""
                {"nomeEstabelecimento": "GATO", "valorTotal": 10.00, "data": "2025-03-07"}""", "erro.nao.e.nota");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "0", "-5.00", "\"\"", "\"ilegivel\""})
    void notaSemValorLegivelAvisaEmVezDeCriarZerada(String valor) {
        esperaErro("""
                {"ehNotaFiscal": true, "nomeEstabelecimento": "PADARIA FICTICIA", "valorTotal": %s, "data": "2025-03-07"}"""
                .formatted(valor), "erro.nota.sem.valor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"07/03/2025\"", "\"2025-02-30\""})
    void notaSemDataLegivelAvisa(String data) {
        esperaErro("""
                {"ehNotaFiscal": true, "nomeEstabelecimento": "PADARIA FICTICIA", "valorTotal": 45.90, "data": %s}"""
                .formatted(data), "erro.nota.sem.data");
    }

    @Test
    void respostaQuebradaDaIaDaErroDeLeitura() throws Exception {
        when(ia.extrairJson(any(), anyString())).thenThrow(new RuntimeException("JSON inválido"));
        assertThatThrownBy(() -> processamento.lerNotaFiscal(new MockMultipartFile("file", "nota.png", "image/png", FOTO), usuario))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo("erro.ler.nota");
    }
}
