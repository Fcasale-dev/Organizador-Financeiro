package com.dashboard.finance_api.seguranca;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

final class ClienteHttp {

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String base;

    ClienteHttp(int porta) {
        this.base = "http://127.0.0.1:" + porta;
    }

    record Resposta(int status, String corpo, java.net.http.HttpHeaders headers) {
        String header(String nome) {
            return headers.firstValue(nome).orElse("");
        }
    }

    static final class Pedido {
        private final HttpRequest.Builder builder;
        private boolean antiCsrf = true;
        private String cookie;

        private Pedido(HttpRequest.Builder builder) {
            this.builder = builder;
        }

        Pedido comToken(String token) {
            this.cookie = "token=" + token;
            return this;
        }

        Pedido comCookie(String nomeEValor) {
            this.cookie = nomeEValor;
            return this;
        }

        Pedido semHeaderAntiCsrf() {
            this.antiCsrf = false;
            return this;
        }

        Pedido header(String nome, String valor) {
            builder.header(nome, valor);
            return this;
        }

        HttpRequest montar() {
            if (antiCsrf) builder.header("X-Requested-With", "XMLHttpRequest");
            if (cookie != null) builder.header("Cookie", cookie);
            return builder.timeout(Duration.ofSeconds(60)).build();
        }
    }

    Pedido get(String caminho) {
        return new Pedido(HttpRequest.newBuilder(URI.create(base + caminho)).GET());
    }

    Pedido delete(String caminho) {
        return new Pedido(HttpRequest.newBuilder(URI.create(base + caminho)).DELETE());
    }

    Pedido options(String caminho) {
        return new Pedido(HttpRequest.newBuilder(URI.create(base + caminho)).method("OPTIONS", HttpRequest.BodyPublishers.noBody()));
    }

    Pedido json(String metodo, String caminho, String corpo) {
        return new Pedido(HttpRequest.newBuilder(URI.create(base + caminho))
                .header("Content-Type", "application/json")
                .method(metodo, HttpRequest.BodyPublishers.ofString(corpo)));
    }

    Pedido arquivo(String caminho, String nomeArquivo, String tipo, byte[] conteudo, String... camposExtras) {
        String fronteira = "----seg" + UUID.randomUUID();
        ByteArrayOutputStream corpo = new ByteArrayOutputStream();
        try {
            for (int i = 0; i + 1 < camposExtras.length; i += 2) {
                corpo.write(("--" + fronteira + "\r\nContent-Disposition: form-data; name=\"" + camposExtras[i]
                        + "\"\r\n\r\n" + camposExtras[i + 1] + "\r\n").getBytes(StandardCharsets.UTF_8));
            }
            corpo.write(("--" + fronteira + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + nomeArquivo
                    + "\"\r\nContent-Type: " + tipo + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            corpo.write(conteudo);
            corpo.write(("\r\n--" + fronteira + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return new Pedido(HttpRequest.newBuilder(URI.create(base + caminho))
                .header("Content-Type", "multipart/form-data; boundary=" + fronteira)
                .POST(HttpRequest.BodyPublishers.ofByteArray(corpo.toByteArray())));
    }

    Resposta enviar(Pedido pedido) {
        try {
            HttpResponse<String> r = http.send(pedido.montar(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Resposta(r.statusCode(), r.body(), r.headers());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
