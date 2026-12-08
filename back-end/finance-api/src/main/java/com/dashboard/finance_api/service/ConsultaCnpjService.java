package com.dashboard.finance_api.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Service
public class ConsultaCnpjService {
    private static final Duration TEMPO_LIMITE = Duration.ofSeconds(3);

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TEMPO_LIMITE).build();

    public String nomeDaEmpresa(String cnpj) {
        String digitos = cnpj.replaceAll("[^0-9]", "");
        if (digitos.length() != 14) return null;

        JsonNode brasilApi = consultar("https://brasilapi.com.br/api/cnpj/v1/" + digitos);
        if (brasilApi != null) {
            String nome = primeiroPreenchido(brasilApi, "nome_fantasia", "razao_social");
            if (nome != null) return nome;
        }

        JsonNode receitaWs = consultar("https://receitaws.com.br/v1/cnpj/" + digitos);
        if (receitaWs != null && "OK".equalsIgnoreCase(receitaWs.path("status").asText())) {
            return primeiroPreenchido(receitaWs, "fantasia", "nome");
        }
        return null;
    }

    public static String formatar(String cnpj) {
        String d = cnpj.replaceAll("[^0-9]", "");
        if (d.length() != 14) return cnpj;
        return d.substring(0, 2) + "." + d.substring(2, 5) + "." + d.substring(5, 8)
                + "/" + d.substring(8, 12) + "-" + d.substring(12);
    }

    private JsonNode consultar(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).timeout(TEMPO_LIMITE).GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() == 200 ? mapper.readTree(response.body()) : null;
        } catch (Exception e) {
            System.err.println("Consulta de CNPJ falhou (" + URI.create(url).getHost() + "): " + e.getClass().getSimpleName());
            return null;
        }
    }

    private String primeiroPreenchido(JsonNode dados, String... campos) {
        for (String campo : campos) {
            String valor = dados.path(campo).asText("");
            if (!valor.isBlank()) return valor;
        }
        return null;
    }
}
