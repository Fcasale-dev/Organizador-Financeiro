package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.CodigoRecuperacao;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.CodigoRecuperacaoRepository;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.util.ErroNegocio;
import com.dashboard.finance_api.util.QrCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

@Service
public class DuasEtapasService {
    static final int QUANTIDADE_CODIGOS_RECUPERACAO = 8;
    // Sem 0/O, 1/I/L: o código é lido de um papel.
    private static final String ALFABETO_RECUPERACAO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    public record Ativacao(String segredo, String qrCode) {
    }

    private final SecureRandom aleatorio = new SecureRandom();

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private CodigoRecuperacaoRepository codigoRepository;

    @Autowired
    private TotpService totp;

    @Autowired
    private CifraDeSegredos cifra;

    public boolean disponivel() {
        return cifra.configurada();
    }

    public long codigosRestantes(Usuario usuario) {
        return codigoRepository.countByUsuarioAndUsadoEmIsNull(usuario);
    }

    @Transactional
    public Ativacao iniciarAtivacao(Usuario usuario) {
        if (!cifra.configurada()) throw new ErroNegocio("duas.etapas.indisponivel");
        Usuario travado = usuarioRepository.travarPorId(usuario.getId()).orElseThrow();
        if (travado.isTotpAtivo()) throw new ErroNegocio("duas.etapas.ja.ativa");

        String segredo = totp.gerarSegredo();
        travado.setTotpSegredo(cifra.cifrar(segredo, travado.getId()));
        travado.setTotpUltimoPasso(null);
        usuarioRepository.save(travado);
        return new Ativacao(segredo, QrCode.comoDataUri(totp.linkParaOApp(segredo, travado.getEmail())));
    }

    // Só liga depois de um código certo: garante que o app do celular ficou com o segredo.
    @Transactional
    public List<String> confirmarAtivacao(Usuario usuario, String codigo) {
        Usuario travado = usuarioRepository.travarPorId(usuario.getId()).orElseThrow();
        if (travado.isTotpAtivo()) throw new ErroNegocio("duas.etapas.ja.ativa");
        if (travado.getTotpSegredo() == null) throw new ErroNegocio("duas.etapas.comece.de.novo");

        long passo = totp.verificar(cifra.decifrar(travado.getTotpSegredo(), travado.getId()), limpar(codigo), null);
        if (passo < 0) return null;

        travado.setTotpAtivo(true);
        travado.setTotpUltimoPasso(passo);
        travado.setVersaoToken(travado.getVersaoToken() + 1);
        usuarioRepository.save(travado);
        return gerarCodigosRecuperacao(travado);
    }

    // Aceita o código do app (6 dígitos) ou um código de recuperação; cada um vale uma vez só.
    @Transactional
    public boolean conferirCodigo(Usuario usuario, String digitado) {
        Usuario travado = usuarioRepository.travarPorId(usuario.getId()).orElseThrow();
        if (!travado.isTotpAtivo()) return false;
        String codigo = limpar(digitado);

        if (codigo.matches("\\d{6}")) {
            long passo = totp.verificar(cifra.decifrar(travado.getTotpSegredo(), travado.getId()), codigo, travado.getTotpUltimoPasso());
            if (passo < 0) return false;
            travado.setTotpUltimoPasso(passo);
            usuarioRepository.save(travado);
            return true;
        }

        return codigoRepository.findByUsuarioAndCodigoHashAndUsadoEmIsNull(travado, hash(codigo))
                .map(recuperacao -> {
                    recuperacao.setUsadoEm(Instant.now());
                    codigoRepository.save(recuperacao);
                    return true;
                })
                .orElse(false);
    }

    @Transactional
    public void desativar(Usuario usuario) {
        Usuario travado = usuarioRepository.travarPorId(usuario.getId()).orElseThrow();
        travado.setTotpAtivo(false);
        travado.setTotpSegredo(null);
        travado.setTotpUltimoPasso(null);
        travado.setVersaoToken(travado.getVersaoToken() + 1);
        usuarioRepository.save(travado);
        codigoRepository.apagarDoUsuario(travado);
    }

    @Transactional
    public List<String> gerarCodigosRecuperacao(Usuario usuario) {
        codigoRepository.apagarDoUsuario(usuario);
        List<String> codigos = new ArrayList<>();
        for (int i = 0; i < QUANTIDADE_CODIGOS_RECUPERACAO; i++) {
            StringBuilder codigo = new StringBuilder();
            for (int c = 0; c < 10; c++) codigo.append(ALFABETO_RECUPERACAO.charAt(aleatorio.nextInt(ALFABETO_RECUPERACAO.length())));
            codigos.add(codigo.substring(0, 5) + "-" + codigo.substring(5));
            codigoRepository.save(new CodigoRecuperacao(usuario, hash(codigo.toString())));
        }
        return codigos;
    }

    // Código do app chega como "123 456" e o de recuperação como "abcde-fghij": compara sem espaço/hífen.
    static String limpar(String codigo) {
        return codigo == null ? "" : codigo.replaceAll("[\\s-]", "").toUpperCase();
    }

    private static String hash(String codigo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(codigo.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
