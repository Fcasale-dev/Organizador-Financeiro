package com.dashboard.finance_api.leitura;

import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.service.GeminiClient;
import com.dashboard.finance_api.service.ProcessamentoService;
import com.dashboard.finance_api.util.ErroNegocio;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class LeituraDeComprovantesTest {

    private ProcessamentoService processamento;
    private GeminiClient ia;
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void preparar() {
        processamento = new ProcessamentoService();
        ia = mock(GeminiClient.class);
        ReflectionTestUtils.setField(processamento, "mensagens", Textos.mensagens());
        ReflectionTestUtils.setField(processamento, "gemini", ia);
        usuario.setNome("Fulano");
    }

    private Transacoes lerComprovante(String arquivo) {
        return processamento.lerComprovante(
                new MockMultipartFile("file", arquivo, "application/pdf", Textos.arquivoDeTeste(arquivo)), usuario);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "comprovante-teste-pix-enviado.pdf,  SAIDA,   PIX,    2026-11-05, 1250.00, Loja Ficticia Exemplo,   E00000000202611051432ABCDEF01234",
            "comprovante-teste-pix-recebido.pdf, ENTRADA, PIX,    2026-11-08, 300.00,  Ciclano Exemplo,         E11111111202611080915ZYXWVU98765",
            "comprovante-teste-boleto.pdf,       SAIDA,   BOLETO, 2026-11-10, 210.50,  Plano De Saude Ficticio, BOLFICT0AUT1234567890ABCD"
    })
    void leComprovantePeloCodigoSemUsarIa(String arquivo, TipoTransacao tipo, TipoOrigem origem, LocalDate data,
                                          String valor, String descricao, String identificador) {
        Transacoes lida = lerComprovante(arquivo);

        assertThat(lida.getTipoTransacao()).isEqualTo(tipo);
        assertThat(lida.getTipoOrigem()).isEqualTo(origem);
        assertThat(lida.getDataGasto()).isEqualTo(data);
        assertThat(lida.getAmount()).isEqualByComparingTo(valor);
        assertThat(lida.getDescricao()).isEqualTo(descricao);
        assertThat(lida.getIdentificadorDocumento()).isEqualTo(identificador);
        assertThat(lida.getStatus()).isEqualTo(StatusTransacao.CONFIRMADA);
        verifyNoInteractions(ia);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "extrato-conta-teste-outubro-2026.pdf,       erro.comprovante.parece.extrato",
            "extrato-conta-teste-novembro-2026.pdf,      erro.comprovante.parece.extrato",
            "fatura-cartao-teste-casos-12-2026.pdf,      erro.comprovante.parece.fatura",
            "fatura-cartao-teste-vencimento-11-2026.pdf, erro.comprovante.parece.fatura"
    })
    void recusaExtratoOuFaturaNoLugarDoComprovante(String arquivo, String chaveDoErro) {
        assertThatThrownBy(() -> lerComprovante(arquivo))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo(chaveDoErro);
        verifyNoInteractions(ia);
    }

    @Test
    void comprovanteSoAceitaPdf() {
        MockMultipartFile foto = new MockMultipartFile("file", "foto.jpg", "image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, 1, 2 });
        assertThatThrownBy(() -> processamento.lerComprovante(foto, usuario))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo("erro.comprovante.so.pdf");
    }

    @Test
    void notaFiscalSoAceitaFoto() {
        MockMultipartFile pdf = new MockMultipartFile("file", "nota.pdf", "application/pdf",
                Textos.arquivoDeTeste("comprovante-teste-boleto.pdf"));
        assertThatThrownBy(() -> processamento.lerNotaFiscal(pdf, usuario))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo("erro.nota.so.foto");
        verifyNoInteractions(ia);
    }

    @Test
    void comprovanteQueOCodigoNaoReconheceERecusadoSemMandarParaIa() throws IOException {
        byte[] pdf = pdfComTexto("Comprovante de transferencia", "Banco Ficticio", "Operacao concluida");
        assertThatThrownBy(() -> processamento.lerComprovante(
                new MockMultipartFile("file", "outro-banco.pdf", "application/pdf", pdf), usuario))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo("erro.nao.e.comprovante");
        verifyNoInteractions(ia);
    }

    @Test
    void pdfNoBotaoDeNotaFiscalERecusadoPeloTipo() {
        byte[] pdf = Textos.arquivoDeTeste("comprovante-teste-boleto.pdf");
        assertThatThrownBy(() -> processamento.conferirTipoDeNotaFiscal(pdf))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo("erro.nota.so.foto");
    }

    @Test
    void fotoNoBotaoDeComprovanteERecusadaPeloTipo() {
        byte[] jpeg = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2 };
        assertThatThrownBy(() -> processamento.conferirTipoDeComprovante(jpeg))
                .isInstanceOf(ErroNegocio.class)
                .extracting(e -> ((ErroNegocio) e).getChave()).isEqualTo("erro.comprovante.so.pdf");
    }

    @Test
    void tipoCertoPassaPelaConferencia() {
        processamento.conferirTipoDeComprovante(Textos.arquivoDeTeste("comprovante-teste-boleto.pdf"));
        processamento.conferirTipoDeNotaFiscal(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1 });
    }

    private static byte[] pdfComTexto(String... linhas) throws IOException {
        try (PDDocument documento = new PDDocument()) {
            PDPage pagina = new PDPage();
            documento.addPage(pagina);
            try (PDPageContentStream cs = new PDPageContentStream(documento, pagina)) {
                float y = 700;
                for (String linha : linhas) {
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 12);
                    cs.newLineAtOffset(72, y);
                    cs.showText(linha);
                    cs.endText();
                    y -= 20;
                }
            }
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            documento.save(saida);
            return saida.toByteArray();
        }
    }
}
