package com.dashboard.finance_api.config;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.service.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

@Component
public class SecurityFilter extends OncePerRequestFilter {
    public static final String COOKIE_TOKEN = "token";

    // Header customizado exige preflight de CORS: outro site não consegue enviá-lo junto com o cookie.
    public static final String HEADER_ANTI_CSRF = "X-Requested-With";

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String token = recuperarToken(request);
        if (token != null) {
            DecodedJWT jwt = jwtService.validarToken(token);
            if (jwt != null) {
                usuarioRepository.findByEmail(jwt.getSubject())
                        .filter(usuario -> jwtService.versaoValida(jwt, usuario))
                        .ifPresent(usuario -> {
                            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(usuario, null, Collections.emptyList());
                            SecurityContextHolder.getContext().setAuthentication(authentication);
                        });
            }
        }
        filterChain.doFilter(request, response);
    }

    private String recuperarToken(HttpServletRequest request) {
        if (!"XMLHttpRequest".equals(request.getHeader(HEADER_ANTI_CSRF)) || request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (COOKIE_TOKEN.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
