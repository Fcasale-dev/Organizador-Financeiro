package com.dashboard.finance_api.apoio;

import com.dashboard.finance_api.util.Mensagens;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

public final class Textos {

    private Textos() {
    }

    public static Mensagens mensagens() {
        ResourceBundleMessageSource fonte = new ResourceBundleMessageSource();
        fonte.setBasename("messages");
        fonte.setDefaultEncoding("UTF-8");
        fonte.setFallbackToSystemLocale(false);
        Mensagens mensagens = new Mensagens();
        ReflectionTestUtils.setField(mensagens, "messageSource", fonte);
        return mensagens;
    }

    public static byte[] arquivoDeTeste(String nome) {
        try (InputStream entrada = Textos.class.getResourceAsStream("/extratos/" + nome)) {
            if (entrada == null) throw new IllegalArgumentException("Arquivo de teste não encontrado: " + nome);
            return entrada.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
