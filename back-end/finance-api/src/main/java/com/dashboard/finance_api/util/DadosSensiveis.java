package com.dashboard.finance_api.util;

import java.util.regex.Pattern;

public final class DadosSensiveis {
    // 123.456.789-00, 12345678900 ou meio pontuado (•*x = dígito escondido pelo banco); não pega trecho de número maior.
    private static final Pattern CPF = Pattern.compile(
            "(?<![\\d•*])[\\d•*xX]{3}\\.?[\\d•*xX]{3}\\.?[\\d•*xX]{3}[-.]?[\\d•*xX]{2}(?![\\d•*])");

    private static final Pattern AGENCIA_CONTA = Pattern.compile(
            "(?i)\\b(ag[eê]ncia|ag\\.?|conta|c/c)(\\s*:?\\s*)\\d[\\d.\\-]*");

    private static final Pattern CONTA_FORMATADA = Pattern.compile(
            "\\b\\d{4}\\.\\d{2}\\.\\d{6}-\\d\\b|\\b\\d{2}\\.\\d{6}-\\d\\b");

    private static final Pattern CARTAO = Pattern.compile("\\b(?:\\d[ -]?){9,15}(\\d{4})\\b");

    private DadosSensiveis() {
    }

    public static String mascarar(String texto) {
        if (texto == null || texto.isEmpty()) return texto;
        String resultado = CPF.matcher(texto).replaceAll("***.***.***-**");
        resultado = AGENCIA_CONTA.matcher(resultado).replaceAll("$1$2****");
        resultado = CONTA_FORMATADA.matcher(resultado).replaceAll("****");
        resultado = CARTAO.matcher(resultado).replaceAll("**** $1");
        return resultado;
    }
}
