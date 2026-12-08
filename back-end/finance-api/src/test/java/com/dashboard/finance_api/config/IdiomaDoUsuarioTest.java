package com.dashboard.finance_api.config;

import com.dashboard.finance_api.entity.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class IdiomaDoUsuarioTest {

    private final IdiomaDoUsuario resolver = new IdiomaDoUsuario();

    @AfterEach
    void sair() {
        SecurityContextHolder.clearContext();
    }

    private void logar(String idioma) {
        Usuario usuario = new Usuario();
        usuario.setIdioma(idioma);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, Collections.emptyList()));
    }

    private MockHttpServletRequest navegadorEm(String idioma) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", idioma);
        return request;
    }

    @Test
    void logadoEmPortuguesComNavegadorEmInglesFicaEmPortugues() {
        logar("pt-BR");
        assertThat(resolver.resolveLocale(navegadorEm("en-US,en;q=0.9")).getLanguage()).isEqualTo("pt");
    }

    @Test
    void logadoEmInglesComNavegadorEmPortuguesFicaEmIngles() {
        logar("en");
        assertThat(resolver.resolveLocale(navegadorEm("pt-BR,pt;q=0.9"))).isEqualTo(Locale.ENGLISH);
    }

    @Test
    void semLoginUsaONavegador() {
        assertThat(resolver.resolveLocale(navegadorEm("en-US,en;q=0.9")).getLanguage()).isEqualTo("en");
        assertThat(resolver.resolveLocale(navegadorEm("pt-BR")).getLanguage()).isEqualTo("pt");
    }

    @Test
    void semLoginENavegadorEmOutraLinguaFicaEmPortugues() {
        assertThat(resolver.resolveLocale(navegadorEm("fr-FR")).getLanguage()).isEqualTo("pt");
        assertThat(resolver.resolveLocale(new MockHttpServletRequest()).getLanguage()).isEqualTo("pt");
    }
}
