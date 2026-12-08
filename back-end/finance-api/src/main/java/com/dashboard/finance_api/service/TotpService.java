package com.dashboard.finance_api.service;

import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;

// RFC 6238 com os parâmetros que todo app autenticador aceita: HMAC-SHA1, 6 dígitos, 30 s.
@Service
public class TotpService {
    static final int PERIODO_SEGUNDOS = 30;
    // Aceita o intervalo anterior e o seguinte: relógio do celular adiantado/atrasado e tempo de digitar.
    private static final int TOLERANCIA = 1;
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private final SecureRandom aleatorio = new SecureRandom();
    Clock relogio = Clock.systemUTC();

    public String gerarSegredo() {
        byte[] bytes = new byte[20];
        aleatorio.nextBytes(bytes);
        return base32(bytes);
    }

    public String linkParaOApp(String segredo, String conta) {
        String rotulo = URLEncoder.encode("Organizador:" + conta, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + rotulo + "?secret=" + segredo + "&issuer=Organizador&algorithm=SHA1&digits=6&period=30";
    }

    // Devolve o intervalo que bateu (para gravar e barrar a reutilização) ou -1.
    public long verificar(String segredo, String codigo, Long ultimoPassoUsado) {
        if (segredo == null || codigo == null || !codigo.matches("\\d{6}")) return -1;
        byte[] chave = deBase32(segredo);
        long agora = relogio.millis() / 1000 / PERIODO_SEGUNDOS;
        long encontrado = -1;
        for (long passo = agora - TOLERANCIA; passo <= agora + TOLERANCIA; passo++) {
            boolean bate = MessageDigest.isEqual(codigo(chave, passo).getBytes(StandardCharsets.US_ASCII),
                    codigo.getBytes(StandardCharsets.US_ASCII));
            if (bate && (ultimoPassoUsado == null || passo > ultimoPassoUsado)) encontrado = passo;
        }
        return encontrado;
    }

    static String codigo(byte[] chave, long passo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(chave, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(passo).array());
            int inicio = hash[hash.length - 1] & 0x0f;
            int numero = ((hash[inicio] & 0x7f) << 24) | ((hash[inicio + 1] & 0xff) << 16)
                    | ((hash[inicio + 2] & 0xff) << 8) | (hash[inicio + 3] & 0xff);
            return String.format("%06d", numero % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String base32(byte[] bytes) {
        StringBuilder saida = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                saida.append(BASE32.charAt((buffer >> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) saida.append(BASE32.charAt((buffer << (5 - bits)) & 31));
        return saida.toString();
    }

    static byte[] deBase32(String texto) {
        String limpo = texto.replace("=", "").replace(" ", "").toUpperCase();
        ByteBuffer saida = ByteBuffer.allocate(limpo.length() * 5 / 8);
        int buffer = 0, bits = 0;
        for (char c : limpo.toCharArray()) {
            int valor = BASE32.indexOf(c);
            if (valor < 0) throw new IllegalArgumentException("segredo fora do Base32");
            buffer = (buffer << 5) | valor;
            bits += 5;
            if (bits >= 8) {
                saida.put((byte) (buffer >> (bits - 8)));
                bits -= 8;
            }
        }
        return saida.array();
    }
}
