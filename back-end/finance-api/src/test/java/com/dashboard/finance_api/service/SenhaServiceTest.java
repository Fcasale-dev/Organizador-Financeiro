package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.TokenRedefinicaoSenha;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.TokenRedefinicaoSenhaRepository;
import com.dashboard.finance_api.repository.UsuarioRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SenhaServiceTest {

    private final SenhaService service = new SenhaService();
    private final TokenRedefinicaoSenhaRepository tokens = mock(TokenRedefinicaoSenhaRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final EmailService email = mock(EmailService.class);
    private final List<TokenRedefinicaoSenha> guardados = new ArrayList<>();
    private Usuario usuario;

    @BeforeEach
    void preparar() {
        usuario = new Usuario(1L, "Teste", "teste@exemplo.local", "hash-qualquer");
        ReflectionTestUtils.setField(service, "tokenRepository", tokens);
        ReflectionTestUtils.setField(service, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(service, "emailService", email);
        ReflectionTestUtils.setField(service, "passwordEncoder", new BCryptPasswordEncoder(4));
        ReflectionTestUtils.setField(service, "frontUrl", "https://app.exemplo.local/");

        when(usuarios.buscarPorEmailComTrava(anyString())).thenReturn(Optional.of(usuario));
        when(usuarios.save(any())).thenAnswer(i -> i.getArgument(0));
        when(tokens.save(any())).thenAnswer(i -> { guardados.add(i.getArgument(0)); return i.getArgument(0); });
        doAnswer(i -> { guardados.clear(); return null; }).when(tokens).apagarDoUsuario(any());
        when(tokens.findByTokenHash(anyString())).thenAnswer(i -> guardados.stream()
                .filter(t -> t.getTokenHash().equals(i.getArgument(0))).findFirst());
    }

    @AfterEach
    void limpar() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private String pedirLink() {
        service.solicitarRedefinicao("teste@exemplo.local");
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(email, atLeastOnce()).enviarLinkRedefinicao(eq(usuario), link.capture());
        return link.getValue().substring(link.getValue().indexOf("#token=") + 7);
    }

    @Test
    void linkRecemPedidoValeEDeixaDeValerDepoisDeUsado() {
        String token = pedirLink();
        assertThat(service.linkValido(token)).isTrue();

        assertThat(service.redefinirComToken(token, "senha-nova-bem-grande")).isTrue();
        assertThat(service.linkValido(token)).isFalse();
    }

    @Test
    void pedirOutroLinkAnulaOAnterior() {
        String primeiro = pedirLink();
        String segundo = pedirLink();
        assertThat(service.linkValido(primeiro)).isFalse();
        assertThat(service.linkValido(segundo)).isTrue();
    }

    @Test
    void linkVencidoInventadoOuVazioNaoVale() {
        String token = pedirLink();
        TokenRedefinicaoSenha atual = guardados.getFirst();
        guardados.set(0, new TokenRedefinicaoSenha(usuario, atual.getTokenHash(), Instant.now().minusSeconds(1)));

        assertThat(service.linkValido(token)).isFalse();
        assertThat(service.linkValido("token-inventado")).isFalse();
        assertThat(service.linkValido("")).isFalse();
        assertThat(service.linkValido(null)).isFalse();
    }

    @Test
    void trocarASenhaAvisaPorEmail() {
        service.definirSenha(usuario, "senha-nova-bem-grande");
        verify(email).enviarAvisoSenhaAlterada(usuario);
    }

    @Test
    void avisoSoSaiDepoisQueATrocaFoiGravada() {
        TransactionSynchronizationManager.initSynchronization();
        service.definirSenha(usuario, "senha-nova-bem-grande");
        verify(email, never()).enviarAvisoSenhaAlterada(any());

        List<TransactionSynchronization> pendentes = TransactionSynchronizationManager.getSynchronizations();
        pendentes.forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verify(email, never()).enviarAvisoSenhaAlterada(any());

        pendentes.forEach(TransactionSynchronization::afterCommit);
        verify(email).enviarAvisoSenhaAlterada(usuario);
    }
}
