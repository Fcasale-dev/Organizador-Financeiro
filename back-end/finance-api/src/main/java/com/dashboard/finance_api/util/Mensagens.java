package com.dashboard.finance_api.util;

import com.dashboard.finance_api.entity.Usuario;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class Mensagens {
    public static final String PORTUGUES = "pt-BR";
    public static final String INGLES = "en";

    @Autowired
    private MessageSource messageSource;

    public String get(String chave, Object... argumentos) {
        return messageSource.getMessage(chave, argumentos, LocaleContextHolder.getLocale());
    }

    public String get(ErroNegocio erro) {
        return get(erro.getChave(), erro.getArgumentos());
    }

    public String doUsuario(Usuario usuario, String chave, Object... argumentos) {
        return messageSource.getMessage(chave, argumentos, locale(usuario.getIdioma()));
    }

    // Dados gravados e relatórios sempre em português; o idioma da conta vale só para a interface (decisão do usuário).
    public String emPortugues(String chave, Object... argumentos) {
        return messageSource.getMessage(chave, argumentos, locale(PORTUGUES));
    }

    public static Locale locale(String idioma) {
        return INGLES.equals(idioma) ? Locale.ENGLISH : Locale.forLanguageTag(PORTUGUES);
    }

    public static boolean idiomaValido(String idioma) {
        return PORTUGUES.equals(idioma) || INGLES.equals(idioma);
    }
}
