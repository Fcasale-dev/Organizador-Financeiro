package com.dashboard.finance_api.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.dashboard.finance_api.util.ErroNegocio;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class GeminiClient {
    private static final String URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent";
    private static final int MAX_TENTATIVAS = 3;

    private static final Duration TEMPO_CONEXAO = Duration.ofSeconds(10);
    private static final Duration TEMPO_RESPOSTA = Duration.ofSeconds(30);

    public record Imagem(String base64, String mimeType) {
    }

    @Value("${api.ai.secret-key}")
    private String chave;

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TEMPO_CONEXAO).build();

    public JsonNode extrairJson(Imagem imagem, String instrucao) throws Exception {
        String texto = enviar(imagem, instrucao);

        return mapper.readTree(texto.replace("```json", "").replace("```", "").trim());
    }

    private String enviar(Imagem imagem, String instrucao) throws Exception {
        Map<String, Object> corpo = Map.of(
                "contents", List.of(Map.of("parts", List.of(
                        Map.of("text", instrucao),
                        Map.of("inlineData", Map.of("mimeType", imagem.mimeType(), "data", imagem.base64()))))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "maxOutputTokens", 16384,

                        "thinkingConfig", Map.of("thinkingLevel", "minimal")));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(URL))
                .timeout(TEMPO_RESPOSTA)
                .header("Content-Type", "application/json")

                // Chave no header, não na URL: URLs acabam em logs.
                .header("x-goog-api-key", chave)
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(corpo)))
                .build();

        for (int tentativa = 1; ; tentativa++) {
            HttpResponse<String> response;
            try {
                response = http.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (HttpTimeoutException e) {
                System.err.println("Gemini não respondeu a tempo (" + e.getClass().getSimpleName() + ")");
                throw new ErroNegocio("erro.ia.demorou");
            } catch (IOException e) {
                System.err.println("Falha de conexão com o Gemini: " + e.getClass().getSimpleName());
                throw new ErroNegocio("erro.ia.indisponivel");
            }
            int status = response.statusCode();

            if (status == 200) {
                return mapper.readTree(response.body())
                        .path("candidates").get(0).path("content").path("parts").get(0).path("text").asText();
            }

            // 429 com "PerDay" = cota diária esgotada; sem isso é limite por minuto.
            if (status == 429 && response.body().contains("PerDay")) {
                throw new ErroNegocio("erro.ia.limite.diario");
            }

            if ((status == 503 || status == 429) && tentativa < MAX_TENTATIVAS) {
                System.err.println("Gemini indisponível (status " + status + "), tentativa "
                        + tentativa + "/" + MAX_TENTATIVAS + ". Tentando de novo...");
                Thread.sleep(2000L * tentativa);
                continue;
            }

            System.err.println("Erro na API do Gemini (status " + status + ")");
            throw new ErroNegocio("erro.ia.indisponivel");
        }
    }
}
