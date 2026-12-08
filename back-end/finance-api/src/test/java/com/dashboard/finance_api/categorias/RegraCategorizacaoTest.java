package com.dashboard.finance_api.categorias;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.RegraCategorizacao;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.RegraCategorizacaoRepository;
import com.dashboard.finance_api.service.RegraCategorizacaoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RegraCategorizacaoTest {

    private final List<RegraCategorizacao> regras = new ArrayList<>();
    private final Usuario usuario = new Usuario();
    private final RegraCategorizacaoService service = new RegraCategorizacaoService();
    private long proximoId = 1;

    private final Categorias saude = categoria(1, "Saúde");
    private final Categorias mercado = categoria(2, "Mercado");
    private final Categorias compras = categoria(3, "Compras online");
    private final Categorias aluguel = categoria(4, "Aluguel");

    private static Categorias categoria(long id, String nome) {
        Categorias c = new Categorias();
        ReflectionTestUtils.setField(c, "id", id);
        c.setNomeCategoria(nome);
        return c;
    }

    @BeforeEach
    void preparar() {
        RegraCategorizacaoRepository repo = mock(RegraCategorizacaoRepository.class);
        when(repo.findByUsuario(any())).thenAnswer(i -> new ArrayList<>(regras));
        when(repo.findByUsuarioAndPadraoTexto(any(), any())).thenAnswer(i -> regras.stream()
                .filter(r -> r.getPadraoTexto().equals(i.getArgument(1))).findFirst());
        when(repo.save(any())).thenAnswer(i -> {
            RegraCategorizacao r = i.getArgument(0);
            if (r.getId() == null) {
                ReflectionTestUtils.setField(r, "id", proximoId++);
                regras.add(r);
            }
            return r;
        });
        doAnswer(i -> regras.remove((RegraCategorizacao) i.getArgument(0))).when(repo).delete(any());
        ReflectionTestUtils.setField(service, "regraRepository", repo);
    }

    private Categorias categoriaDe(String descricao) {
        return service.tentarCategorizarAutomaticamente(usuario, descricao);
    }

    @Test
    void palavrasNoMeioNaoAtrapalham() {
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO PLANO SAUDE EXEMPLO", saude);

        assertThat(categoriaDe("PAGAMENTO DE BOLETO OUTROS BANCOS PLANO SAUDE EXEMPLO")).isSameAs(saude);
        assertThat(categoriaDe("PAGTO TITULO PLANO SAUDE EXEMPLO 0423")).isSameAs(saude);
    }

    @Test
    void numerosEDatasNaoAtrapalham() {
        service.aprenderRegra(usuario, "COMPRA CARTAO SUPERMERCADO FICTICIO 1234", mercado);

        assertThat(categoriaDe("COMPRA CARTAO SUPERMERCADO FICTICIO 9876 (compra em 03/12/2026)")).isSameAs(mercado);
    }

    @Test
    void faltandoUmaPalavraDaRegraNaoPega() {
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO PLANO SAUDE EXEMPLO", saude);

        assertThat(categoriaDe("PAGAMENTO DE BOLETO ESCOLA EXEMPLO")).isNull();
    }

    @Test
    void aMaisEspecificaGanha() {
        service.aprenderRegra(usuario, "MERCADO", mercado);
        service.aprenderRegra(usuario, "MERCADO LIVRE", compras);

        assertThat(categoriaDe("COMPRA MERCADO LIVRE PEDIDO")).isSameAs(compras);
        assertThat(categoriaDe("MERCADO DO BAIRRO")).isSameAs(mercado);
    }

    @Test
    void enviadoERecebidoSaoDiferentes() {
        service.aprenderRegra(usuario, "PIX ENVIADO FULANO EXEMPLO", aluguel);

        assertThat(categoriaDe("PIX ENVIADO FULANO EXEMPLO DA SILVA")).isSameAs(aluguel);
        assertThat(categoriaDe("PIX RECEBIDO FULANO EXEMPLO")).isNull();
    }

    @Test
    void trocarACategoriaDeUmaVariacaoTrocaAsEquivalentes() {
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO PLANO SAUDE EXEMPLO", saude);
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO OUTROS BANCOS PLANO SAUDE EXEMPLO", compras);

        assertThat(categoriaDe("PAGAMENTO DE BOLETO PLANO SAUDE EXEMPLO")).isSameAs(compras);
        assertThat(regras).allMatch(r -> r.getCategoria() == compras);
    }

    @Test
    void tirarACategoriaEsqueceAsVariacoes() {
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO PLANO SAUDE EXEMPLO", saude);
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO OUTROS BANCOS PLANO SAUDE EXEMPLO", saude);

        service.esquecerRegra(usuario, "PAGAMENTO DE BOLETO PLANO SAUDE EXEMPLO");

        assertThat(regras).isEmpty();
        assertThat(categoriaDe("PAGAMENTO DE BOLETO OUTROS BANCOS PLANO SAUDE EXEMPLO")).isNull();
    }

    @Test
    void regraSoComPalavrasGenericasValeSoParaADescricaoIgual() {
        service.aprenderRegra(usuario, "PAGAMENTO DE BOLETO", saude);

        assertThat(categoriaDe("PAGAMENTO DE BOLETO OUTROS BANCOS")).isNull();
        assertThat(categoriaDe("Pagamento de boleto")).isSameAs(saude);
    }
}
