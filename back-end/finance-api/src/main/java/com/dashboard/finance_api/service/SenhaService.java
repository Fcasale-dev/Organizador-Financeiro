package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.TokenRedefinicaoSenha;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.TokenRedefinicaoSenhaRepository;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.util.ErroNegocio;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class SenhaService {
    public static final Duration VALIDADE_LINK = Duration.ofMinutes(30);
    public static final int TAMANHO_MINIMO = 10;

    // BCrypt ignora o que passa de 72 bytes.
    public static final int TAMANHO_MAXIMO_BYTES = 72;

    private final SecureRandom aleatorio = new SecureRandom();

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private TokenRedefinicaoSenhaRepository tokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EmailService emailService;

    @Value("${app.front.url}")
    private String frontUrl;

    public void validarForca(String senha) {
        if (senha == null || senha.length() < TAMANHO_MINIMO) {
            throw new ErroNegocio("senha.minimo", TAMANHO_MINIMO);
        }
        if (senha.getBytes(StandardCharsets.UTF_8).length > TAMANHO_MAXIMO_BYTES) {
            throw new ErroNegocio("senha.maximo", TAMANHO_MAXIMO_BYTES);
        }
        if (senha.isBlank()) {
            throw new ErroNegocio("senha.espacos");
        }
    }

    // Assíncrono para o tempo de resposta não revelar se o e-mail está cadastrado.
    @Async
    @Transactional
    public void solicitarRedefinicao(String email) {
        // Trava a linha: clique duplo causava deadlock no MySQL e um dos e-mails se perdia.
        Optional<Usuario> usuarioOpt = usuarioRepository.buscarPorEmailComTrava(email.trim());
        if (usuarioOpt.isEmpty()) {
            System.err.println("Esqueceu a senha: e-mail não cadastrado, nenhum link enviado.");
            return;
        }
        Usuario usuario = usuarioOpt.get();

        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        tokenRepository.apagarDoUsuario(usuario);
        tokenRepository.save(new TokenRedefinicaoSenha(usuario, hash(token), Instant.now().plus(VALIDADE_LINK)));

        // Token no fragmento (#): não vai para o servidor nem no Referer.
        String link = frontUrl.replaceAll("/+$", "") + "/redefinir-senha.html#token=" + token;
        emailService.enviarLinkRedefinicao(usuario, link);
    }

    @Transactional
    public boolean linkValido(String token) {
        return usuarioDoLink(token).isPresent();
    }

    @Transactional
    public Optional<Usuario> usuarioDoLink(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return tokenRepository.findByTokenHash(hash(token))
                .filter(TokenRedefinicaoSenha::podeSerUsado)
                .map(TokenRedefinicaoSenha::getUsuario);
    }

    @Transactional
    public boolean redefinirComToken(String token, String novaSenha) {
        if (token == null || token.isBlank()) return false;
        Optional<TokenRedefinicaoSenha> registro = tokenRepository.findByTokenHash(hash(token));
        if (registro.isEmpty() || !registro.get().podeSerUsado()) return false;

        Usuario usuario = registro.get().getUsuario();
        definirSenha(usuario, novaSenha);
        tokenRepository.apagarDoUsuario(usuario);
        return true;
    }

    public boolean senhaConfere(Usuario usuario, String senha) {
        return senha != null && passwordEncoder.matches(senha, usuario.getSenha());
    }

    @Transactional
    public Usuario definirSenha(Usuario usuario, String novaSenha) {
        usuario.setSenha(passwordEncoder.encode(novaSenha));
        usuario.setVersaoToken(usuario.getVersaoToken() + 1);
        Usuario salvo = usuarioRepository.save(usuario);
        avisarDepoisDeGravar(salvo);
        return salvo;
    }

    // Só avisa se a troca foi gravada de fato; um rollback não pode gerar e-mail de "senha alterada".
    private void avisarDepoisDeGravar(Usuario usuario) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            emailService.enviarAvisoSenhaAlterada(usuario);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                emailService.enviarAvisoSenhaAlterada(usuario);
            }
        });
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
