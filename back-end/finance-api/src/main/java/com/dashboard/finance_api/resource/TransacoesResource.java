package com.dashboard.finance_api.resource;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.dashboard.finance_api.dto.RelatorioAnual;
import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.service.CategoriasService;
import com.dashboard.finance_api.service.ProcessamentoService;
import com.dashboard.finance_api.service.RelatorioAnualPdf;
import com.dashboard.finance_api.service.RelatorioAnualPlanilha;
import com.dashboard.finance_api.service.RelatorioAnualService;
import com.dashboard.finance_api.service.RegraCategorizacaoService;
import com.dashboard.finance_api.service.TransacoesService;
import com.dashboard.finance_api.util.ErroNegocio;
import com.dashboard.finance_api.util.Mensagens;
import org.springframework.context.i18n.LocaleContextHolder;

@RestController
@RequestMapping("/api/transacoes")
public class TransacoesResource {
    @Autowired
    private TransacoesService transacoesService;

    @Autowired
    private ProcessamentoService processamentoService;

    @Autowired
    private RegraCategorizacaoService regraCategorizacaoService;

    @Autowired
    private CategoriasService categoriasService;

    @Autowired
    private Mensagens mensagens;

    @Autowired
    private RelatorioAnualService relatorioAnualService;

    @Autowired
    private RelatorioAnualPdf relatorioAnualPdf;

    @Autowired
    private RelatorioAnualPlanilha relatorioAnualPlanilha;

    private ResponseEntity<?> respostaDeErroNoUpload(Exception e) {
        if (e instanceof ErroNegocio erro) {
            return ResponseEntity.badRequest().body(mensagens.get(erro));
        }
        System.err.println("Erro inesperado no upload: " + e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(mensagens.get("erro.inesperado"));
    }

    private static final int MAX_MOVIMENTACOES = 5000;

    private void exigirMovimentacoes(List<Transacoes> transacoesExtraidas) {
        if (transacoesExtraidas.isEmpty()) {
            throw new ErroNegocio("erro.nao.e.extrato");
        }
        if (transacoesExtraidas.size() > MAX_MOVIMENTACOES) {
            throw new ErroNegocio("erro.extrato.grande", MAX_MOVIMENTACOES);
        }
    }

    private static BigDecimal valorValido(BigDecimal valor) {
        if (valor == null) return null;
        BigDecimal arredondado = valor.setScale(2, java.math.RoundingMode.HALF_UP);
        return arredondado.signum() <= 0 || arredondado.compareTo(new BigDecimal("99999999.99")) > 0 ? null : arredondado;
    }

    private static boolean dataValida(LocalDate data) {
        return data != null && data.getYear() >= 1900 && data.getYear() <= 9999;
    }

    private TipoOrigem origemDoExtrato(String origem) {
        try {
            TipoOrigem tipo = TipoOrigem.valueOf(origem.toUpperCase());
            if (tipo == TipoOrigem.CARTAO_CREDITO || tipo == TipoOrigem.CONTA_BANCARIA) return tipo;
        } catch (IllegalArgumentException ignorada) {
        }
        throw new ErroNegocio("origem.invalida");
    }

    private Usuario usuarioLogado() {
        return (Usuario) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    // 404 (e não 403) para transação de outro usuário: não revela quais IDs existem.
    private Optional<Transacoes> buscarDoUsuarioLogado(Long id) {
        Long usuarioId = usuarioLogado().getId();
        return transacoesService.buscarPorId(id)
                .filter(t -> t.getUsuario() != null && usuarioId.equals(t.getUsuario().getId()));
    }

    @GetMapping
    public ResponseEntity<List<Transacoes>> listarTodas() {
        List<Transacoes> transacoes = transacoesService.listarPorUsuario(usuarioLogado());
        return ResponseEntity.ok(transacoes);
    }

    // Formato de UUID (8-4-4-4-12 hexadecimais), gerado no aparelho por crypto.randomUUID().
    private static final java.util.regex.Pattern CODIGO_DO_APARELHO =
            java.util.regex.Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    @PostMapping
    public ResponseEntity<?> criar(@RequestBody Transacoes transacao,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String chaveDoAparelho) {
        Usuario usuario = usuarioLogado();
        transacao.setId(null);
        transacao.setUsuario(usuario);
        transacao.setStatus(StatusTransacao.CONFIRMADA);
        transacao.setImportacao(null);
        transacao.setPagamentoId(null);
        transacao.setEstornoDe(null);

        // Gasto lançado offline: o reenvio (resposta perdida no caminho) devolve o que já foi gravado.
        String idCliente = chaveDoAparelho != null && CODIGO_DO_APARELHO.matcher(chaveDoAparelho).matches()
                ? chaveDoAparelho.toLowerCase(Locale.ROOT) : null;
        transacao.setIdCliente(idCliente);
        if (idCliente != null) {
            Optional<Transacoes> jaGravada = transacoesService.lancadaNoAparelho(usuario, idCliente);
            if (jaGravada.isPresent()) return ResponseEntity.ok(jaGravada.get());
        }

        String erro = validarManual(transacao, transacao);
        if (erro != null) return ResponseEntity.badRequest().body(erro);

        Transacoes novaTransacao;
        try {
            novaTransacao = transacoesService.salvar(transacao);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // Dois envios do mesmo gasto ao mesmo tempo: a chave única barrou o segundo.
            if (idCliente == null) throw e;
            return transacoesService.lancadaNoAparelho(usuario, idCliente)
                    .<ResponseEntity<?>>map(ResponseEntity::ok).orElseThrow(() -> e);
        }
        novaTransacao = transacoesService.ligarAoPagamento(novaTransacao);
        return ResponseEntity.status(HttpStatus.CREATED).body(novaTransacao);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> editarManual(@PathVariable Long id, @RequestBody Transacoes dados) {
        Optional<Transacoes> encontrada = buscarDoUsuarioLogado(id);
        if (encontrada.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("transacao.nao.encontrada"));
        }
        Transacoes transacao = encontrada.get();
        if (!transacao.isManual()) return ResponseEntity.badRequest().body(mensagens.get("transacao.so.manual"));

        String erro = validarManual(dados, transacao);
        if (erro != null) return ResponseEntity.badRequest().body(erro);

        transacao.setPagamentoId(null);
        Transacoes salva = transacoesService.salvar(transacao);
        return ResponseEntity.ok(transacoesService.ligarAoPagamento(salva));
    }

    private String validarManual(Transacoes dados, Transacoes destino) {
        String descricao = dados.getDescricao() == null ? "" : dados.getDescricao().trim();
        if (descricao.isEmpty() || descricao.length() > 255) return mensagens.get("descricao.tamanho");
        BigDecimal valor = valorValido(dados.getAmount());
        if (valor == null) return mensagens.get("valor.invalido");
        if (!dataValida(dados.getDataGasto()) || dados.getTipoTransacao() == null || dados.getTipoOrigem() == null) {
            return mensagens.get("valor.data.formato");
        }
        if (dados.getTipoOrigem() == TipoOrigem.NOTA_FISCAL) return mensagens.get("origem.manual.invalida");

        Categorias categoria = null;
        if (dados.getCategoria() != null) {
            Long categoriaId = dados.getCategoria().getId();
            Optional<Categorias> encontrada = categoriaId == null ? Optional.empty()
                    : categoriasService.buscarDoUsuario(categoriaId, usuarioLogado());
            if (encontrada.isEmpty()) return mensagens.get("categoria.invalida");
            categoria = encontrada.get();
        }

        destino.setDescricao(descricao.toUpperCase(Locale.forLanguageTag("pt-BR")));
        destino.setAmount(valor);
        destino.setDataGasto(dados.getDataGasto());
        destino.setTipoTransacao(dados.getTipoTransacao());
        destino.setTipoOrigem(dados.getTipoOrigem());
        destino.setCategoria(categoria);
        return null;
    }

    @GetMapping("/usuario/{id}")
    public ResponseEntity<List<Transacoes>> listarPorUsuario(@PathVariable Long id) {
        Usuario usuario = usuarioLogado();
        if (!usuario.getId().equals(id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        List<Transacoes> transacoes = transacoesService.listarPorUsuario(usuario);
        return ResponseEntity.ok(transacoes);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deletar(@PathVariable Long id) {
        Optional<Transacoes> transacao = buscarDoUsuarioLogado(id);
        if (transacao.isPresent()) {
            transacoesService.deletar(transacao.get());
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("transacao.nao.encontrada"));
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadComprovante(@RequestParam("file") MultipartFile file) {
        try {
            if (file.isEmpty()) return ResponseEntity.badRequest().body(mensagens.get("arquivo.vazio"));

            Usuario usuarioLogado = (Usuario) SecurityContextHolder.getContext().getAuthentication().getPrincipal();

            processamentoService.conferirTipoDeComprovante(file.getBytes());
            return salvarDocumento(file, usuarioLogado, "COMPROVANTE", "comprovante.ja.importado",
                    () -> processamentoService.lerComprovante(file, usuarioLogado));
        } catch (Exception e) {
            return respostaDeErroNoUpload(e);
        }
    }

    @PostMapping(value = "/upload/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadPdf(@RequestParam("file") MultipartFile file, @RequestParam("origem") String origem) {
        try {
            if (file.isEmpty()) return ResponseEntity.badRequest().body(mensagens.get("arquivo.vazio"));

            TipoOrigem origemEnum = origemDoExtrato(origem);
            Usuario usuarioLogado = (Usuario) SecurityContextHolder.getContext().getAuthentication().getPrincipal();

            List<Transacoes> transacoesExtraidas = processamentoService.processarExtratoPdf(file, usuarioLogado, origemEnum);
            exigirMovimentacoes(transacoesExtraidas);

            List<Transacoes> salvas = transacoesService.salvarSemDuplicar(
                    transacoesExtraidas, usuarioLogado, file.getOriginalFilename(), "EXTRATO_PDF");

            return ResponseEntity.ok(salvas);
        } catch (Exception e) {
            return respostaDeErroNoUpload(e);
        }
    }

    @PostMapping(value = "/upload/nota-fiscal", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadNotaFiscal(@RequestParam("file") MultipartFile file) {
        try {
            if (file.isEmpty()) return ResponseEntity.badRequest().body(mensagens.get("arquivo.vazio"));

            Usuario usuarioLogado = (Usuario) SecurityContextHolder.getContext().getAuthentication().getPrincipal();

            processamentoService.conferirTipoDeNotaFiscal(file.getBytes());
            return salvarDocumento(file, usuarioLogado, "NOTA_FISCAL", "nota.ja.importada",
                    () -> processamentoService.lerNotaFiscal(file, usuarioLogado));
        } catch (Exception e) {
            return respostaDeErroNoUpload(e);
        }
    }

    private ResponseEntity<?> salvarDocumento(MultipartFile file, Usuario usuario, String tipo, String chaveRepetido,
                                              Supplier<Transacoes> leitura) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes()));
        if (transacoesService.arquivoJaImportado(usuario, hash)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(mensagens.get(chaveRepetido));
        }
        TransacoesService.ResultadoDocumento resultado =
                transacoesService.salvarDocumento(leitura.get(), usuario, file.getOriginalFilename(), tipo, hash);
        if (resultado.repetido()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(mensagens.get(chaveRepetido));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(resultado.salva());
    }

    @PatchMapping("/{id}/categoria")
    public ResponseEntity<?> atualizarCategoria(@PathVariable Long id, @RequestBody Map<String, Object> payload) {
        Optional<Transacoes> transacaoOpt = buscarDoUsuarioLogado(id);
        if (transacaoOpt.isPresent()) {
            Transacoes transacao = transacaoOpt.get();
            Object catIdObj = payload.get("categoriaId");

            if (catIdObj == null || "null".equals(catIdObj.toString()) || "".equals(catIdObj.toString())) {
                return ResponseEntity.ok(transacoesService.removerCategoria(transacao));
            } else {
                Long categoriaId;
                try {
                    categoriaId = Long.valueOf(catIdObj.toString());
                } catch (NumberFormatException e) {
                    return ResponseEntity.badRequest().body(mensagens.get("categoria.invalida"));
                }

                Optional<Categorias> categoriaOpt = categoriasService.buscarDoUsuario(categoriaId, usuarioLogado());
                if (categoriaOpt.isEmpty()) {
                    return ResponseEntity.badRequest().body(mensagens.get("categoria.invalida"));
                }
                Categorias categoria = categoriaOpt.get();
                transacao.setCategoria(categoria);

                regraCategorizacaoService.aprenderRegra(transacao.getUsuario(), transacao.getDescricao(), categoria);
            }

            transacoesService.salvar(transacao);
            return ResponseEntity.ok(transacao);
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("transacao.nao.encontrada"));
    }

    @GetMapping("/{id}/parecidas")
    public ResponseEntity<?> parecidas(@PathVariable Long id) {
        Optional<Transacoes> transacao = buscarDoUsuarioLogado(id);
        if (transacao.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("transacao.nao.encontrada"));
        }
        List<Long> ids = transacoesService.parecidasComOutraCategoria(transacao.get()).stream()
                .map(Transacoes::getId).toList();
        return ResponseEntity.ok(Map.of("ids", ids));
    }

    @PatchMapping("/{id}/categoria/parecidas")
    public ResponseEntity<?> aplicarNasParecidas(@PathVariable Long id) {
        Optional<Transacoes> transacao = buscarDoUsuarioLogado(id);
        if (transacao.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("transacao.nao.encontrada"));
        }
        List<Long> ids = transacoesService.aplicarCategoriaNasParecidas(transacao.get()).stream()
                .map(Transacoes::getId).toList();
        return ResponseEntity.ok(Map.of("ids", ids));
    }

    @PatchMapping("/{id}/confirmar")
    public ResponseEntity<?> confirmar(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> payload) {
        Optional<Transacoes> transacaoOpt = buscarDoUsuarioLogado(id);
        if (transacaoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("transacao.nao.encontrada"));
        }
        Transacoes transacao = transacaoOpt.get();
        if (transacao.getStatus() != StatusTransacao.PENDENTE) {
            return ResponseEntity.badRequest().body(mensagens.get("transacao.ja.confirmada"));
        }
        Map<String, Object> dados = payload == null ? Map.of() : payload;

        try {
            if (dados.get("descricao") != null) {
                String descricao = dados.get("descricao").toString().trim();
                if (descricao.isEmpty() || descricao.length() > 255) {
                    return ResponseEntity.badRequest().body(mensagens.get("descricao.tamanho"));
                }
                transacao.setDescricao(descricao);
            }
            if (dados.get("amount") != null) {
                BigDecimal valor = valorValido(new BigDecimal(dados.get("amount").toString()));
                if (valor == null) {
                    return ResponseEntity.badRequest().body(mensagens.get("valor.invalido"));
                }
                transacao.setAmount(valor);
            }
            if (dados.get("dataGasto") != null) {
                LocalDate data = LocalDate.parse(dados.get("dataGasto").toString());
                if (!dataValida(data)) return ResponseEntity.badRequest().body(mensagens.get("valor.data.formato"));
                transacao.setDataGasto(data);
            }
        } catch (NumberFormatException | DateTimeParseException e) {
            return ResponseEntity.badRequest().body(mensagens.get("valor.data.formato"));
        }

        if (dados.containsKey("categoriaId")) {
            Object catIdObj = dados.get("categoriaId");
            if (catIdObj == null || catIdObj.toString().isBlank()) {
                transacao.setCategoria(null);
            } else {
                Optional<Categorias> categoria;
                try {
                    categoria = categoriasService.buscarDoUsuario(Long.valueOf(catIdObj.toString()), usuarioLogado());
                } catch (NumberFormatException e) {
                    categoria = Optional.empty();
                }
                if (categoria.isEmpty()) {
                    return ResponseEntity.badRequest().body(mensagens.get("categoria.invalida"));
                }
                transacao.setCategoria(categoria.get());
            }
        }

        transacao.setStatus(StatusTransacao.CONFIRMADA);
        Transacoes salva = transacoesService.salvar(transacao);
        transacoesService.ligarAoPagamento(salva);

        if (salva.getCategoria() != null) {
            regraCategorizacaoService.aprenderRegra(salva.getUsuario(), salva.getDescricao(), salva.getCategoria());
        }
        return ResponseEntity.ok(salva);
    }

    @GetMapping("/importacoes")
    public ResponseEntity<?> historicoImportacoes(@RequestParam(required = false) List<String> tipos,
                                                  @RequestParam(defaultValue = "10") int limite) {
        List<String> filtro = (tipos == null || tipos.isEmpty()) ? TransacoesService.TIPOS_IMPORTACAO : tipos;
        if (!TransacoesService.TIPOS_IMPORTACAO.containsAll(filtro)) {
            return ResponseEntity.badRequest().body(mensagens.get("tipo.upload.invalido"));
        }
        int limiteSeguro = Math.max(1, Math.min(limite, 50));
        return ResponseEntity.ok(transacoesService.historicoImportacoes(usuarioLogado(), filtro, limiteSeguro));
    }

    @GetMapping("/importacoes/ultima")
    public ResponseEntity<?> ultimaImportacao() {
        return transacoesService.ultimaImportacao(usuarioLogado())
                .<ResponseEntity<?>>map(importacao -> ResponseEntity.ok(Map.of(
                        "importacao", importacao,
                        "transacoes", transacoesService.transacoesDaImportacao(importacao))))
                .orElse(ResponseEntity.noContent().build());
    }

    @DeleteMapping("/importacoes/{id}")
    public ResponseEntity<?> apagarImportacao(@PathVariable Long id) {
        return transacoesService.buscarImportacao(id, usuarioLogado())
                .<ResponseEntity<?>>map(importacao -> {
                    TransacoesService.ResultadoApagar resultado = transacoesService.apagarImportacao(importacao);
                    return ResponseEntity.ok(Map.of("apagadas", resultado.apagadas(), "reenviar", resultado.reenviar()));
                })
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("upload.nao.encontrado")));
    }

    @GetMapping("/relatorio-anual")
    public ResponseEntity<?> relatorioAnual(@RequestParam int ano, @RequestParam(required = false) Integer mes,
                                            @RequestParam(defaultValue = "pdf") String formato) {
        if (!"pdf".equals(formato) && !"xlsx".equals(formato)) {
            return ResponseEntity.badRequest().body(mensagens.get("relatorio.formato.invalido"));
        }
        Usuario usuario = usuarioLogado();
        // Documento sempre em pt-BR; os erros seguem o idioma da conta, por isso o locale volta no finally.
        Locale idiomaDaConta = LocaleContextHolder.getLocale();
        try {
            RelatorioAnual relatorio = mes == null ? relatorioAnualService.montar(usuario, ano)
                    : relatorioAnualService.montarMensal(usuario, ano, mes);
            boolean planilha = "xlsx".equals(formato);
            LocaleContextHolder.setLocale(Mensagens.locale(Mensagens.PORTUGUES));
            byte[] arquivo = planilha ? relatorioAnualPlanilha.gerar(relatorio, usuario.getNome())
                    : relatorioAnualPdf.gerar(relatorio, usuario.getNome());
            MediaType tipo = planilha
                    ? MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                    : MediaType.APPLICATION_PDF;
            String nomeArquivo = (mes == null ? mensagens.get("relatorio.arquivo", String.valueOf(ano))
                    : mensagens.get("relatorio.arquivo.mensal", String.format("%d-%02d", ano, mes))) + "." + formato;
            return ResponseEntity.ok()
                    .contentType(tipo)
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nomeArquivo).build().toString())
                    // Dados financeiros: sem cache de navegador nem de proxy.
                    .cacheControl(CacheControl.noStore())
                    .body(arquivo);
        } catch (java.io.IOException e) {
            LocaleContextHolder.setLocale(idiomaDaConta);
            System.err.println("Erro ao gerar o relatório anual: " + e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(mensagens.get("erro.inesperado"));
        } finally {
            LocaleContextHolder.setLocale(idiomaDaConta);
        }
    }
}
