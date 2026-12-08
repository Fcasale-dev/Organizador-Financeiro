package com.dashboard.finance_api.config;

import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.util.Mensagens;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

import java.util.List;
import java.util.Locale;

@Component("localeResolver")
public class IdiomaDoUsuario implements LocaleResolver {

    private final AcceptHeaderLocaleResolver doNavegador = new AcceptHeaderLocaleResolver();

    public IdiomaDoUsuario() {
        doNavegador.setSupportedLocales(List.of(Locale.forLanguageTag(Mensagens.PORTUGUES), Locale.ENGLISH));
        doNavegador.setDefaultLocale(Locale.forLanguageTag(Mensagens.PORTUGUES));
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        Authentication login = SecurityContextHolder.getContext().getAuthentication();
        if (login != null && login.getPrincipal() instanceof Usuario usuario && Mensagens.idiomaValido(usuario.getIdioma())) {
            return Mensagens.locale(usuario.getIdioma());
        }
        return doNavegador.resolveLocale(request);
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        throw new UnsupportedOperationException("o idioma vem do cadastro do usuário");
    }
}
