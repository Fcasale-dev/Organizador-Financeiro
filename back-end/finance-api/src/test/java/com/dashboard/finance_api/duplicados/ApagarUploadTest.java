package com.dashboard.finance_api.duplicados;

import com.dashboard.finance_api.apoio.BancoFalso;
import com.dashboard.finance_api.entity.Importacao;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.TransacoesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.dashboard.finance_api.apoio.BancoFalso.extrato;
import static com.dashboard.finance_api.apoio.BancoFalso.tx;
import static org.assertj.core.api.Assertions.assertThat;

class ApagarUploadTest {

    private BancoFalso banco;
    private TransacoesService service;

    @BeforeEach
    void preparar() {
        banco = new BancoFalso();
        service = banco.service;
    }

    private List<Transacoes> enviar(String nome, List<Transacoes> linhas) {
        return service.salvarSemDuplicar(new ArrayList<>(linhas), banco.usuario, nome, "EXTRATO_PDF");
    }

    private List<Transacoes> deNovembro() {
        return extrato("2026-11-05;TARIFA;30.00", "2026-11-10;LUZ;120.00", "2026-11-20;AGUA;80.00");
    }

    @Test
    void apagarOErradoAvisaParaReenviarOCertoEReenviarCompleta() {
        enviar("errado.pdf", extrato("2026-10-20;MERCADO;50.00", "2026-11-05;TARIFA;30.00", "2026-11-10;LUZ;120.00"));
        enviar("certo.pdf", deNovembro());
        assertThat(banco.daImportacao(banco.importacao("certo.pdf"))).hasSize(1);

        TransacoesService.ResultadoApagar resultado = service.apagarImportacao(banco.importacao("errado.pdf"));
        assertThat(resultado.apagadas()).isEqualTo(3);
        assertThat(resultado.reenviar()).containsExactly("certo.pdf");

        enviar("certo.pdf", deNovembro());
        assertThat(banco.transacoes).extracting(Transacoes::getDescricao).containsExactlyInAnyOrder("TARIFA", "LUZ", "AGUA");
    }

    @Test
    void avisaMesmoQuandoOCertoNaoTrouxeNadaNovo() {
        enviar("errado.pdf", extrato("2026-09-05;TARIFA;30.00", "2026-09-10;LUZ;120.00"));
        assertThat(enviar("certo.pdf", extrato("2026-09-05;TARIFA;30.00", "2026-09-10;LUZ;120.00"))).isEmpty();

        assertThat(service.apagarImportacao(banco.importacao("errado.pdf")).reenviar()).containsExactly("certo.pdf");
    }

    @Test
    void naoAvisaSobreExtratoEnviadoAntesNemDeOutroPeriodo() {
        enviar("antes.pdf", extrato("2026-08-05;TARIFA;30.00"));
        enviar("apagar.pdf", extrato("2026-08-05;TARIFA;30.00", "2026-08-07;PADARIA;9.00"));
        enviar("dezembro.pdf", extrato("2026-12-01;OUTRO;10.00"));

        assertThat(service.apagarImportacao(banco.importacao("apagar.pdf")).reenviar()).isEmpty();
    }

    @Test
    void apagarComprovanteAvisaSobreOExtratoQuePulouALinhaDele() {
        Importacao comprovante = new Importacao(banco.usuario, "comprovante.pdf", "COMPROVANTE");
        comprovante.setId(0L);
        banco.importacoes.add(comprovante);
        Transacoes pix = tx("2026-07-10", "Fulano", "200.00", TipoTransacao.SAIDA, TipoOrigem.PIX);
        pix.setImportacao(comprovante);
        banco.transacoes.add(pix);

        enviar("julho.pdf", List.of(
                tx("2026-07-10", "PIX ENVIADO FULANO", "200.00", TipoTransacao.SAIDA, TipoOrigem.PIX),
                tx("2026-07-15", "MERCADO", "70.00", TipoTransacao.SAIDA, TipoOrigem.CONTA_BANCARIA)));
        assertThat(banco.daImportacao(banco.importacao("julho.pdf"))).hasSize(1);

        assertThat(service.apagarImportacao(comprovante).reenviar()).containsExactly("julho.pdf");
    }
}
