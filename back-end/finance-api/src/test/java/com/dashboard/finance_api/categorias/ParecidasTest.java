package com.dashboard.finance_api.categorias;

import com.dashboard.finance_api.apoio.BancoFalso;
import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.RegraCategorizacaoService;
import com.dashboard.finance_api.service.TransacoesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static com.dashboard.finance_api.apoio.BancoFalso.tx;
import static org.assertj.core.api.Assertions.assertThat;

class ParecidasTest {

    private BancoFalso banco;
    private TransacoesService service;
    private final Categorias saude = categoria(1, "Saúde");
    private final Categorias casa = categoria(2, "Casa");

    private static Categorias categoria(long id, String nome) {
        Categorias c = new Categorias();
        ReflectionTestUtils.setField(c, "id", id);
        c.setNomeCategoria(nome);
        return c;
    }

    @BeforeEach
    void preparar() {
        banco = new BancoFalso();
        service = banco.service;
    }

    private Transacoes salvar(String data, String descricao, String valor, Categorias categoria) {
        Transacoes t = tx(data, descricao, valor, TipoTransacao.SAIDA, TipoOrigem.CONTA_BANCARIA);
        t.setCategoria(categoria);
        return service.salvar(t);
    }

    @Test
    void mesmoNomeComValorEPalavrasGenericasDiferentesEParecida() {
        assertThat(RegraCategorizacaoService.parecida(
                "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO",
                "PAGAMENTO DE BOLETO OUTROS BANCOS ENERGIA ELETRICA EXEMPLO")).isTrue();
        assertThat(RegraCategorizacaoService.parecida(
                "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO",
                "PAGAMENTO DE BOLETO AGUA EXEMPLO")).isFalse();
    }

    @Test
    void soPalavrasGenericasPrecisaSerIgual() {
        assertThat(RegraCategorizacaoService.parecida("PAGAMENTO DE BOLETO", "PAGAMENTO DE BOLETO")).isTrue();
        assertThat(RegraCategorizacaoService.parecida("PAGAMENTO DE BOLETO", "PAGAMENTO DE BOLETO AGUA EXEMPLO")).isFalse();
    }

    @Test
    void mudaAsParecidasDeCategoriaENaoMexeNasOutras() {
        Transacoes modelo = salvar("2026-11-05", "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO", "180.00", saude);
        Transacoes outroMes = salvar("2026-10-05", "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO", "210.50", saude);
        Transacoes outroBanco = salvar("2026-09-05", "PAGAMENTO DE BOLETO OUTROS BANCOS ENERGIA ELETRICA EXEMPLO", "150.00", null);
        Transacoes jaEmCasa = salvar("2026-08-05", "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO", "175.00", casa);
        Transacoes plano = salvar("2026-11-06", "PAGAMENTO DE BOLETO PLANO DE SAUDE FICTICIO", "300.00", saude);

        modelo.setCategoria(casa);
        assertThat(service.parecidasComOutraCategoria(modelo)).containsExactlyInAnyOrder(outroMes, outroBanco);

        List<Transacoes> mudaram = service.aplicarCategoriaNasParecidas(modelo);

        assertThat(mudaram).containsExactlyInAnyOrder(outroMes, outroBanco);
        assertThat(outroMes.getCategoria()).isSameAs(casa);
        assertThat(outroBanco.getCategoria()).isSameAs(casa);
        assertThat(jaEmCasa.getCategoria()).isSameAs(casa);
        assertThat(plano.getCategoria()).isSameAs(saude);
        assertThat(service.parecidasComOutraCategoria(modelo)).isEmpty();
    }

    @Test
    void tirarACategoriaTiraDasParecidas() {
        Transacoes modelo = salvar("2026-11-05", "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO", "180.00", saude);
        Transacoes outra = salvar("2026-10-05", "PAGAMENTO DE BOLETO ENERGIA ELETRICA EXEMPLO", "99.90", saude);

        modelo.setCategoria(null);
        service.aplicarCategoriaNasParecidas(modelo);

        assertThat(outra.getCategoria()).isNull();
    }
}
