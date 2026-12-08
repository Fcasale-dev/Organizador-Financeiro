package com.dashboard.finance_api.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

// Segredo do autenticador cifrado com chave que fica fora do banco: cópia do banco ou backup não gera códigos.
@Service
public class CifraDeSegredos {
    private static final int TAMANHO_IV = 12;
    private static final int TAMANHO_TAG_BITS = 128;

    private final SecureRandom aleatorio = new SecureRandom();
    private final SecretKeySpec chave;

    public CifraDeSegredos(@Value("${app.totp.chave:}") String chaveBase64) {
        SecretKeySpec lida = null;
        if (chaveBase64 != null && !chaveBase64.isBlank()) {
            byte[] bytes = Base64.getDecoder().decode(chaveBase64.trim());
            if (bytes.length != 32) {
                throw new IllegalStateException("TOTP_ENCRYPTION_KEY precisa ter 32 bytes em Base64 (openssl rand -base64 32).");
            }
            lida = new SecretKeySpec(bytes, "AES");
        }
        this.chave = lida;
    }

    public boolean configurada() {
        return chave != null;
    }

    // O id do usuário entra como dado associado: o segredo copiado para a linha de outro usuário não abre.
    public String cifrar(String texto, long usuarioId) {
        try {
            byte[] iv = new byte[TAMANHO_IV];
            aleatorio.nextBytes(iv);
            Cipher cifra = Cipher.getInstance("AES/GCM/NoPadding");
            cifra.init(Cipher.ENCRYPT_MODE, exigirChave(), new GCMParameterSpec(TAMANHO_TAG_BITS, iv));
            cifra.updateAAD(dadoAssociado(usuarioId));
            byte[] cifrado = cifra.doFinal(texto.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + cifrado.length).put(iv).put(cifrado).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public String decifrar(String guardado, long usuarioId) {
        try {
            byte[] tudo = Base64.getDecoder().decode(guardado);
            Cipher cifra = Cipher.getInstance("AES/GCM/NoPadding");
            cifra.init(Cipher.DECRYPT_MODE, exigirChave(), new GCMParameterSpec(TAMANHO_TAG_BITS, tudo, 0, TAMANHO_IV));
            cifra.updateAAD(dadoAssociado(usuarioId));
            return new String(cifra.doFinal(tudo, TAMANHO_IV, tudo.length - TAMANHO_IV), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Segredo da verificação em duas etapas não abre com a chave atual.");
        }
    }

    private SecretKeySpec exigirChave() {
        if (chave == null) throw new IllegalStateException("TOTP_ENCRYPTION_KEY não configurada.");
        return chave;
    }

    private static byte[] dadoAssociado(long usuarioId) {
        return ("usuario:" + usuarioId).getBytes(StandardCharsets.UTF_8);
    }
}
