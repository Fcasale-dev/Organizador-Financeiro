package com.dashboard.finance_api.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.dashboard.finance_api.entity.Usuario;

import jakarta.annotation.PostConstruct;

@Service
public class JwtService {
    public static final Duration VALIDADE = Duration.ofHours(24);
    public static final Duration VALIDADE_DUAS_ETAPAS = Duration.ofMinutes(5);
    // Emissor diferente: o passe da 2ª etapa não é aceito como sessão (validarToken exige "finance-api").
    private static final String EMISSOR_DUAS_ETAPAS = "finance-api-2fa";

    @Value("${api.security.token.secret}")
    private String secret;

    @PostConstruct
    void validarSegredo() {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET precisa ter pelo menos 32 caracteres.");
        }
    }

    public String gerarToken(Usuario usuario) {
        Algorithm algoritmo = Algorithm.HMAC256(secret);
        return JWT.create()
                .withIssuer("finance-api")
                .withSubject(usuario.getEmail())
                .withClaim("id", usuario.getId())
                .withClaim("nome", usuario.getNome())
                .withClaim("ver", usuario.getVersaoToken())
                .withExpiresAt(new Date(System.currentTimeMillis() + VALIDADE.toMillis()))
                .sign(algoritmo);
    }

    public DecodedJWT validarToken(String token) {
        try {
            Algorithm algoritmo = Algorithm.HMAC256(secret);
            return JWT.require(algoritmo)
                    .withIssuer("finance-api")
                    .build()
                    .verify(token);
        } catch (JWTVerificationException exception) {
            return null;
        }
    }

    public String gerarTokenDuasEtapas(Usuario usuario) {
        return JWT.create()
                .withIssuer(EMISSOR_DUAS_ETAPAS)
                .withSubject(usuario.getEmail())
                .withClaim("ver", usuario.getVersaoToken())
                .withExpiresAt(new Date(System.currentTimeMillis() + VALIDADE_DUAS_ETAPAS.toMillis()))
                .sign(Algorithm.HMAC256(secret));
    }

    public DecodedJWT validarTokenDuasEtapas(String token) {
        try {
            return JWT.require(Algorithm.HMAC256(secret)).withIssuer(EMISSOR_DUAS_ETAPAS).build().verify(token);
        } catch (JWTVerificationException exception) {
            return null;
        }
    }

    public boolean versaoValida(DecodedJWT token, Usuario usuario) {
        Integer versao = token.getClaim("ver").asInt();
        return versao != null && versao == usuario.getVersaoToken();
    }
}
