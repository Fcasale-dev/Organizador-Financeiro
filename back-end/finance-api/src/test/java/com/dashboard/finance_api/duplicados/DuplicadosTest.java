package com.dashboard.finance_api.duplicados;

import com.dashboard.finance_api.apoio.BancoFalso;
import com.dashboard.finance_api.entity.Importacao;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.TransacoesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.dashboard.finance_api.apoio.BancoFalso.tx;
import static org.assertj.core.api.Assertions.assertThat;

class DuplicadosTest {

    private static final TipoTransacao SAIDA = TipoTransacao.SAIDA;
    private static final TipoTransacao ENTRADA = TipoTransacao.ENTRADA;

    private BancoFalso banco;
    private TransacoesService service;

    @BeforeEach
    void preparar() {
        banco = new BancoFalso();
        service = banco.service;
    }

    private Transacoes comprovante(String data, String descricao, String valor, TipoTransacao tipo, TipoOrigem origem, String id) {
        Transacoes t = tx(data, descricao, valor, tipo, origem);
        t.setIdentificadorDocumento(id);
        return t;
    }

    private TransacoesService.ResultadoDocumento enviarComprovante(Transacoes t, String hash) {
        return service.salvarDocumento(t, banco.usuario, "comprovante.pdf", "COMPROVANTE", hash);
    }

    private List<Transacoes> enviarExtrato(String nome, Transacoes... linhas) {
        return service.salvarSemDuplicar(new ArrayList<>(List.of(linhas)), banco.usuario, nome, "EXTRATO_PDF");
    }

    @Test
    void mesmoExtratoEnviadoDuasVezesNaoDuplica() {
        Transacoes[] linhas = {
                tx("2026-11-04", "PIX RECEBIDO EMPRESA", "5200.00", ENTRADA, TipoOrigem.PIX),
                tx("2026-11-25", "TARIFA PACOTE", "39.90", SAIDA, TipoOrigem.CONTA_BANCARIA) };
        assertThat(enviarExtrato("novembro.pdf", linhas)).hasSize(2);

        assertThat(enviarExtrato("novembro.pdf",
                tx("2026-11-04", "PIX RECEBIDO EMPRESA", "5200.00", ENTRADA, TipoOrigem.PIX),
                tx("2026-11-25", "TARIFA PACOTE", "39.90", SAIDA, TipoOrigem.CONTA_BANCARIA))).isEmpty();
        assertThat(banco.transacoes).hasSize(2);
    }

    @Test
    void duasLinhasIguaisNoMesmoExtratoEntramAsDuas() {
        assertThat(enviarExtrato("x.pdf",
                tx("2026-11-20", "PIX ENVIADO LOJA X", "50.00", SAIDA, TipoOrigem.PIX),
                tx("2026-11-20", "PIX ENVIADO LOJA X", "50.00", SAIDA, TipoOrigem.PIX))).hasSize(2);
    }

    @Test
    void doisPixIguaisComCodigosDiferentesEntramOsDois() {
        var primeiro = enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, "E1AAAAAAAAAAAAAAAAAAAAAAAAAAAAA1"), "h1");
        var segundo = enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, "E1AAAAAAAAAAAAAAAAAAAAAAAAAAAAA2"), "h2");

        assertThat(primeiro.repetido()).isFalse();
        assertThat(segundo.repetido()).isFalse();
        assertThat(segundo.salva().isPossivelDuplicada()).isFalse();
    }

    @Test
    void mesmoComprovanteEmOutroArquivoERecusadoPeloCodigo() {
        enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, "E1AAAAAAAAAAAAAAAAAAAAAAAAAAAAA1"), "h1");
        var deNovo = enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, "E1AAAAAAAAAAAAAAAAAAAAAAAAAAAAA1"), "h3");

        assertThat(deNovo.repetido()).isTrue();
    }

    @Test
    void mesmoArquivoERecusadoAntesDeLerEVoltaASerAceitoSeForApagado() {
        enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, "E1AAAAAAAAAAAAAAAAAAAAAAAAAAAAA1"), "h1");
        assertThat(service.arquivoJaImportado(banco.usuario, "h1")).isTrue();

        banco.transacoes.removeIf(t -> "h1".equals(t.getImportacao().getHashArquivo()));
        assertThat(service.arquivoJaImportado(banco.usuario, "h1")).isFalse();
    }

    @Test
    void comprovanteSemCodigoIgualAOutroEntraPendenteComAviso() {
        enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, null), "h1");
        var igual = enviarComprovante(comprovante("2026-11-05", "FULANO", "50.00", SAIDA, TipoOrigem.PIX, null), "h2");

        assertThat(igual.repetido()).isFalse();
        assertThat(igual.salva().isPossivelDuplicada()).isTrue();
        assertThat(igual.salva().getStatus()).isEqualTo(StatusTransacao.PENDENTE);
    }

    @Test
    void comprovantesPrimeiroExtratoDepois() {
        enviarComprovante(comprovante("2026-11-13", "Pichau Informatica", "3369.97", SAIDA, TipoOrigem.PIX, "E1"), "a");
        enviarComprovante(comprovante("2026-11-08", "Ciclano Exemplo", "300.00", ENTRADA, TipoOrigem.PIX, "E2"), "b");
        enviarComprovante(comprovante("2026-11-20", "Loja X", "50.00", SAIDA, TipoOrigem.PIX, "E3"), "c");

        List<Transacoes> salvas = enviarExtrato("extrato.pdf",
                tx("2026-11-13", "PIX ENVIADO PICHAU INFORMATICA", "3369.97", SAIDA, TipoOrigem.PIX),
                tx("2026-11-08", "PIX RECEBIDO CICLANO", "300.00", ENTRADA, TipoOrigem.PIX),
                tx("2026-11-20", "PIX ENVIADO LOJA X", "50.00", SAIDA, TipoOrigem.PIX),
                tx("2026-11-20", "PIX ENVIADO LOJA X", "50.00", SAIDA, TipoOrigem.PIX),
                tx("2026-11-13", "PIX RECEBIDO PICHAU", "3369.97", ENTRADA, TipoOrigem.PIX),
                tx("2026-11-13", "MERCADO", "88.00", SAIDA, TipoOrigem.CONTA_BANCARIA));

        assertThat(salvas).extracting(Transacoes::getDescricao)
                .containsExactly("PIX ENVIADO LOJA X", "PIX RECEBIDO PICHAU", "MERCADO");
    }

    @Test
    void extratoPrimeiroComprovanteDepois() {
        enviarExtrato("ext.pdf", tx("2026-11-11", "PAGTO TITULO UNIMED", "510.86", SAIDA, TipoOrigem.BOLETO));

        var doBoleto = enviarComprovante(comprovante("2026-11-11", "Unimed", "510.86", SAIDA, TipoOrigem.BOLETO, "BOL1"), "h");
        var semPar = enviarComprovante(comprovante("2026-11-11", "Outro Pix", "77.00", SAIDA, TipoOrigem.PIX, "E9"), "h2");

        assertThat(doBoleto.salva().isPossivelDuplicada()).isTrue();
        assertThat(doBoleto.salva().getStatus()).isEqualTo(StatusTransacao.PENDENTE);
        assertThat(semPar.salva().isPossivelDuplicada()).isFalse();
        assertThat(semPar.salva().getStatus()).isEqualTo(StatusTransacao.CONFIRMADA);
    }

    @Test
    void faturaDoCartaoNaoEComparadaComComprovante() {
        enviarComprovante(comprovante("2026-11-15", "Pix", "99.00", SAIDA, TipoOrigem.PIX, "E10"), "h3");

        assertThat(enviarExtrato("fatura.pdf", tx("2026-11-15", "COMPRA LOJA", "99.00", SAIDA, TipoOrigem.CARTAO_CREDITO))).hasSize(1);
    }

    @Test
    void extratoGuardaOPeriodoDoArquivoInteiro() {
        enviarExtrato("a.pdf", tx("2026-10-05", "JA EXISTIA", "10.00", SAIDA, TipoOrigem.CONTA_BANCARIA));
        enviarExtrato("b.pdf",
                tx("2026-10-05", "JA EXISTIA", "10.00", SAIDA, TipoOrigem.CONTA_BANCARIA),
                tx("2026-10-28", "NOVA", "20.00", SAIDA, TipoOrigem.CONTA_BANCARIA));

        Importacao b = banco.importacao("b.pdf");
        assertThat(b.getPeriodoInicio()).hasToString("2026-10-05");
        assertThat(b.getPeriodoFim()).hasToString("2026-10-28");
        assertThat(banco.daImportacao(b)).hasSize(1);
    }
}
