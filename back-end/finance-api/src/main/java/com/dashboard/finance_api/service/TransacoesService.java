package com.dashboard.finance_api.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dashboard.finance_api.dto.ImportacaoResumo;
import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Importacao;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.repository.ImportacaoRepository;
import com.dashboard.finance_api.repository.TransacoesRepository;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.util.DadosSensiveis;
import com.dashboard.finance_api.util.ErroNegocio;

@Service
public class TransacoesService {
    private static final BigDecimal VALOR_MAXIMO = new BigDecimal("99999999.99");

    @Autowired
    private TransacoesRepository transacoesRepository;

    @Autowired
    private RegraCategorizacaoService regraCategorizacaoService;

    @Autowired
    private ImportacaoRepository importacaoRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    public java.util.Optional<Transacoes> lancadaNoAparelho(Usuario usuario, String idCliente) {
        return transacoesRepository.findByUsuarioAndIdCliente(usuario, idCliente);
    }

    public Transacoes salvar(Transacoes transacao) {
        // CPF, agência, conta e cartão nunca são gravados em texto puro.
        transacao.setDescricao(DadosSensiveis.mascarar(transacao.getDescricao()));

        if (transacao.getStatus() == null) {
            transacao.setStatus(StatusTransacao.CONFIRMADA);
        }

        if (transacao.getCategoria() == null) {
            Categorias categoriaAutomatica = regraCategorizacaoService
                    .tentarCategorizarAutomaticamente(transacao.getUsuario(), transacao.getDescricao());
            if (categoriaAutomatica != null) {
                transacao.setCategoria(categoriaAutomatica);
            }
        }
        return transacoesRepository.save(transacao);
    }

    @Transactional
    public Transacoes removerCategoria(Transacoes transacao) {
        transacao.setCategoria(null);
        regraCategorizacaoService.esquecerRegra(transacao.getUsuario(), transacao.getDescricao());
        return transacoesRepository.save(transacao);
    }

    public List<Transacoes> parecidasComOutraCategoria(Transacoes modelo) {
        Long categoriaDaModelo = modelo.getCategoria() == null ? null : modelo.getCategoria().getId();
        return transacoesRepository.findByUsuarioOrderByDataGastoDescIdDesc(modelo.getUsuario()).stream()
                .filter(t -> !t.getId().equals(modelo.getId()))
                .filter(t -> RegraCategorizacaoService.parecida(modelo.getDescricao(), t.getDescricao()))
                .filter(t -> !java.util.Objects.equals(categoriaDaModelo,
                        t.getCategoria() == null ? null : t.getCategoria().getId()))
                .toList();
    }

    @Transactional
    public List<Transacoes> aplicarCategoriaNasParecidas(Transacoes modelo) {
        List<Transacoes> parecidas = parecidasComOutraCategoria(modelo);
        parecidas.forEach(t -> t.setCategoria(modelo.getCategoria()));
        return transacoesRepository.saveAll(parecidas);
    }

    private boolean prepararParaSalvar(Transacoes t) {
        if (t.getAmount() == null || t.getAmount().abs().compareTo(VALOR_MAXIMO) > 0) return false;
        t.setAmount(t.getAmount().setScale(2, RoundingMode.HALF_UP));

        if (t.getAmount().signum() == 0) return false;
        String descricao = DadosSensiveis.mascarar(t.getDescricao() == null ? "" : t.getDescricao().trim());
        t.setDescricao(descricao.length() > 255 ? descricao.substring(0, 255).trim() : descricao);
        return true;
    }

    public record ResultadoDocumento(Transacoes salva, boolean repetido) {
    }

    public boolean arquivoJaImportado(Usuario usuario, String hashArquivo) {
        return importacaoRepository.existeComHash(usuario, hashArquivo);
    }

    // Repetição decidida pelo ID do documento, não por data + valor: dois Pix iguais e legítimos têm IDs diferentes.
    @Transactional
    public ResultadoDocumento salvarDocumento(Transacoes t, Usuario usuario, String nomeArquivo, String tipo, String hashArquivo) {
        if (!prepararParaSalvar(t)) throw new ErroNegocio("valor.invalido");
        String identificador = t.getIdentificadorDocumento();

        usuarioRepository.travarPorId(usuario.getId());
        if (hashArquivo != null && importacaoRepository.existeComHash(usuario, hashArquivo)) {
            return new ResultadoDocumento(null, true);
        }

        if (identificador != null) {
            if (importacaoRepository.existeComIdentificador(usuario, identificador)) {
                return new ResultadoDocumento(null, true);
            }

            t.setPossivelDuplicada(transacoesRepository.contarIguaisSemIdentificador(
                    usuario, t.getDataGasto(), t.getAmount(), t.getDescricao(), t.getTipoTransacao()) > 0);
        } else {
            long iguais = transacoesRepository.countByUsuarioAndDataGastoAndAmountAndDescricaoAndTipoTransacao(
                    usuario, t.getDataGasto(), t.getAmount(), t.getDescricao(), t.getTipoTransacao());
            t.setPossivelDuplicada(iguais > 0);
        }

        if ("COMPROVANTE".equals(tipo) && transacoesRepository.contarLinhasDeExtratoIguais(
                usuario, t.getDataGasto(), t.getAmount(), t.getTipoTransacao()) > 0) {
            t.setPossivelDuplicada(true);
        }

        if (t.isPossivelDuplicada()) t.setStatus(StatusTransacao.PENDENTE);

        Optional<Transacoes> pagamento = "NOTA_FISCAL".equals(tipo) ? pagamentoDaNota(t, usuario) : Optional.empty();

        Importacao importacao = new Importacao(usuario, nomeSeguro(nomeArquivo), tipo);
        importacao.setHashArquivo(hashArquivo);
        importacao.setIdentificador(identificador);
        t.setImportacao(importacaoRepository.save(importacao));
        boolean possivelDuplicada = t.isPossivelDuplicada();
        Transacoes salva = salvar(t);
        pagamento.ifPresent(p -> ligar(salva, p));
        if ("COMPROVANTE".equals(tipo) && !possivelDuplicada) ligarDetalhesAoPagamento(salva, usuario);
        salva.setPossivelDuplicada(possivelDuplicada);
        return new ResultadoDocumento(salva, false);
    }

    private static final int DIAS_DEPOIS_DA_NOTA = 4;
    private static final int DIAS_ANTES_DA_NOTA = 1;
    private static final int DIAS_ATE_O_VENCIMENTO = 45;
    private static final Pattern COMPRA_EM = Pattern.compile("\\(compra em (\\d{2}/\\d{2}/\\d{4})\\)");
    private static final DateTimeFormatter DIA_MES_ANO = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    static LocalDate dataDaCompra(Transacoes t) {
        if (t.getDescricao() != null) {
            Matcher m = COMPRA_EM.matcher(t.getDescricao());
            if (m.find()) {
                try {
                    return LocalDate.parse(m.group(1), DIA_MES_ANO);
                } catch (DateTimeParseException ignorada) {
                }
            }
        }
        return t.getDataGasto();
    }

    private static boolean ehNota(Transacoes t) {
        return t.getImportacao() != null && "NOTA_FISCAL".equals(t.getImportacao().getTipo());
    }

    private static boolean ehManualLigavel(Transacoes t) {
        return t.getImportacao() == null && t.getTipoOrigem() != null && t.getTipoOrigem() != TipoOrigem.DINHEIRO;
    }

    private Optional<Transacoes> pagamentoDe(Transacoes detalhe, Usuario usuario) {
        LocalDate data = detalhe.getDataGasto();
        LocalDate de = data.minusDays(DIAS_ANTES_DA_NOTA);
        LocalDate ate = data.plusDays(DIAS_DEPOIS_DA_NOTA);
        return transacoesRepository.pagamentosSemNota(usuario, detalhe.getAmount(), detalhe.getTipoTransacao(),
                        de, ate.plusDays(DIAS_ATE_O_VENCIMENTO)).stream()
                .filter(p -> entre(dataDaCompra(p), de, ate))
                .min(maisPerto(data));
    }

    private Optional<Transacoes> pagamentoDaNota(Transacoes nota, Usuario usuario) {
        if (nota.getTipoTransacao() != TipoTransacao.SAIDA) return Optional.empty();
        return pagamentoDe(nota, usuario);
    }

    private void ligarDetalhesAoPagamento(Transacoes pagamento, Usuario usuario) {
        LocalDate data = dataDaCompra(pagamento);
        LocalDate de = data.minusDays(DIAS_DEPOIS_DA_NOTA);
        LocalDate ate = data.plusDays(DIAS_ANTES_DA_NOTA);
        if (pagamento.getTipoTransacao() == TipoTransacao.SAIDA) {
            transacoesRepository.notasSemPagamento(usuario, pagamento.getAmount(), TipoTransacao.SAIDA, de, ate)
                    .stream().min(maisPerto(data))
                    .ifPresent(nota -> ligar(nota, pagamento));
        }
        transacoesRepository.manuaisSemPagamento(usuario, pagamento.getAmount(), pagamento.getTipoTransacao(), de, ate)
                .stream().min(maisPerto(data))
                .ifPresent(manual -> ligar(manual, pagamento));
    }

    private static boolean entre(LocalDate data, LocalDate de, LocalDate ate) {
        return !data.isBefore(de) && !data.isAfter(ate);
    }

    private static Comparator<Transacoes> maisPerto(LocalDate data) {
        return Comparator.comparingLong((Transacoes t) -> Math.abs(ChronoUnit.DAYS.between(data, dataDaCompra(t))))
                .thenComparing(Transacoes::getId, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private void ligar(Transacoes detalhe, Transacoes pagamento) {
        detalhe.setPagamentoId(pagamento.getId());
        detalhe.setStatus(StatusTransacao.CONFIRMADA);
        if (pagamento.getCategoria() == null && detalhe.getCategoria() != null) {
            pagamento.setCategoria(detalhe.getCategoria());
            transacoesRepository.save(pagamento);
        } else if (detalhe.getCategoria() == null && pagamento.getCategoria() != null) {
            detalhe.setCategoria(pagamento.getCategoria());
        }
        transacoesRepository.save(detalhe);
    }

    @Transactional
    public Transacoes ligarAoPagamento(Transacoes transacao) {
        if (transacao.getPagamentoId() != null) return transacao;
        if (ehNota(transacao)) {
            pagamentoDaNota(transacao, transacao.getUsuario()).ifPresent(p -> ligar(transacao, p));
        } else if (ehManualLigavel(transacao)) {
            pagamentoDe(transacao, transacao.getUsuario()).ifPresent(p -> ligar(transacao, p));
        }
        return transacao;
    }

    private static final int DIAS_ATE_O_REEMBOLSO = 120;
    private static final List<String> PALAVRAS_DE_REEMBOLSO = List.of("ESTORNO", "DEVOLUCAO", "REEMBOLSO", "CANCELAMENTO");
    private static final Set<String> PALAVRAS_SEM_NOME = Set.of("ESTORNO", "ESTORNADO", "ESTORNADA", "DEVOLUCAO",
            "DEVOLVIDO", "DEVOLVIDA", "REEMBOLSO", "CANCELAMENTO", "CANCELADO", "CANCELADA", "AJUSTE", "CREDITO",
            "COMPRA", "PIX", "ENVIADO", "RECEBIDO", "PAGAMENTO", "DEBITO", "CARTAO", "TED", "DOC", "TRANSFERENCIA",
            "DOS", "DAS", "LTDA");

    private static String semAcentoMaiusculo(String texto) {
        return java.text.Normalizer.normalize(texto == null ? "" : texto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toUpperCase(java.util.Locale.ROOT);
    }

    static boolean pareceReembolso(Transacoes t) {
        if (t.getTipoTransacao() != TipoTransacao.ENTRADA) return false;
        if (t.getTipoOrigem() == TipoOrigem.CARTAO_CREDITO) return true;
        String texto = semAcentoMaiusculo(t.getDescricao());
        return PALAVRAS_DE_REEMBOLSO.stream().anyMatch(texto::contains);
    }

    static Set<String> palavrasDoNome(String descricao) {
        String texto = semAcentoMaiusculo(descricao).replaceAll("\\(COMPRA EM [^)]*\\)", " ");
        Set<String> palavras = new LinkedHashSet<>();
        for (String palavra : texto.split("[^A-Z0-9]+")) {
            if (palavra.length() >= 3 && !palavra.matches("\\d+") && !PALAVRAS_SEM_NOME.contains(palavra)) palavras.add(palavra);
        }
        return palavras;
    }

    static boolean mesmoNome(Transacoes reembolso, Transacoes compra) {
        Set<String> doReembolso = palavrasDoNome(reembolso.getDescricao());
        Set<String> daCompra = palavrasDoNome(compra.getDescricao());
        if (doReembolso.isEmpty() || daCompra.isEmpty()) return false;
        return daCompra.containsAll(doReembolso) || doReembolso.containsAll(daCompra);
    }

    private void ligarReembolsoECompra(Transacoes linha, Usuario usuario) {
        if (linha.getTipoTransacao() == TipoTransacao.ENTRADA) {
            compraDoReembolso(linha, usuario).ifPresent(compra -> ligarReembolso(linha, compra));
        } else if (linha.getTipoTransacao() == TipoTransacao.SAIDA) {
            reembolsoDaCompra(linha, usuario).ifPresent(reembolso -> ligarReembolso(reembolso, linha));
        }
    }

    private Optional<Transacoes> compraDoReembolso(Transacoes reembolso, Usuario usuario) {
        if (reembolso.getEstornoDe() != null || !pareceReembolso(reembolso)) return Optional.empty();
        LocalDate ate = reembolso.getDataGasto();
        LocalDate de = ate.minusDays(DIAS_ATE_O_REEMBOLSO);
        return transacoesRepository.comprasSemReembolso(usuario, reembolso.getAmount(), de, ate.plusDays(DIAS_ATE_O_VENCIMENTO))
                .stream()
                .filter(compra -> !compra.getId().equals(reembolso.getId()))
                .filter(compra -> entre(dataDaCompra(compra), de, ate))
                .filter(compra -> mesmoNome(reembolso, compra))
                .max(Comparator.comparing((Transacoes compra) -> dataDaCompra(compra)).thenComparing(Transacoes::getId));
    }

    private Optional<Transacoes> reembolsoDaCompra(Transacoes compra, Usuario usuario) {
        if (compra.getPagamentoId() != null) return Optional.empty();
        LocalDate de = dataDaCompra(compra);
        return transacoesRepository.reembolsosSemCompra(usuario, compra.getAmount(), de, de.plusDays(DIAS_ATE_O_REEMBOLSO))
                .stream()
                .filter(reembolso -> !reembolso.getId().equals(compra.getId()))
                .filter(TransacoesService::pareceReembolso)
                .filter(reembolso -> mesmoNome(reembolso, compra))
                .min(Comparator.comparing(Transacoes::getDataGasto).thenComparing(Transacoes::getId));
    }

    private void ligarReembolso(Transacoes reembolso, Transacoes compra) {
        reembolso.setEstornoDe(compra.getId());
        if (reembolso.getCategoria() == null && compra.getCategoria() != null) {
            reembolso.setCategoria(compra.getCategoria());
        } else if (compra.getCategoria() == null && reembolso.getCategoria() != null) {
            compra.setCategoria(reembolso.getCategoria());
            transacoesRepository.save(compra);
        }
        transacoesRepository.save(reembolso);
    }

    @Transactional
    public List<Transacoes> salvarSemDuplicar(List<Transacoes> transacoes, Usuario usuario, String nomeArquivo, String tipo) {
        Map<String, Long> jaNoBanco = new HashMap<>();
        Map<String, Long> vistasNoArquivo = new HashMap<>();

        boolean extrato = tipo != null && tipo.startsWith("EXTRATO");
        Map<String, Long> comprovantesDisponiveis = new HashMap<>();
        List<Transacoes> novas = new ArrayList<>();
        LocalDate periodoInicio = null;
        LocalDate periodoFim = null;

        for (Transacoes t : transacoes) {
            if (!prepararParaSalvar(t)) continue;
            if (periodoInicio == null || t.getDataGasto().isBefore(periodoInicio)) periodoInicio = t.getDataGasto();
            if (periodoFim == null || t.getDataGasto().isAfter(periodoFim)) periodoFim = t.getDataGasto();
            String chave = t.getDataGasto() + "|" + t.getAmount().stripTrailingZeros().toPlainString()
                    + "|" + t.getDescricao() + "|" + t.getTipoTransacao();

            long noBanco = jaNoBanco.computeIfAbsent(chave, k -> transacoesRepository
                    .countByUsuarioAndDataGastoAndAmountAndDescricaoAndTipoTransacao(
                            t.getUsuario(), t.getDataGasto(), t.getAmount(), t.getDescricao(), t.getTipoTransacao()));
            long vistas = vistasNoArquivo.merge(chave, 1L, Long::sum);

            if (vistas > noBanco) {
                if (extrato && t.getTipoOrigem() != TipoOrigem.CARTAO_CREDITO) {
                    String operacao = t.getDataGasto() + "|" + t.getAmount().stripTrailingZeros().toPlainString()
                            + "|" + t.getTipoTransacao();
                    long disponiveis = comprovantesDisponiveis.computeIfAbsent(operacao, k -> transacoesRepository
                            .contarComprovantesIguais(t.getUsuario(), t.getDataGasto(), t.getAmount(), t.getTipoTransacao()));
                    if (disponiveis > 0) {
                        comprovantesDisponiveis.put(operacao, disponiveis - 1);
                        continue;
                    }
                }
                novas.add(t);
            }
        }

        if (novas.isEmpty() && !(extrato && periodoInicio != null)) return novas;

        Importacao nova = new Importacao(usuario, nomeSeguro(nomeArquivo), tipo);
        if (extrato) {
            nova.setPeriodoInicio(periodoInicio);
            nova.setPeriodoFim(periodoFim);
        }
        Importacao importacao = importacaoRepository.save(nova);
        List<Transacoes> salvas = new ArrayList<>();
        for (Transacoes t : novas) {
            t.setImportacao(importacao);
            salvas.add(salvar(t));
        }
        if (extrato) salvas.forEach(linha -> ligarDetalhesAoPagamento(linha, usuario));
        if (extrato) salvas.forEach(linha -> ligarReembolsoECompra(linha, usuario));
        return salvas;
    }

    private String nomeSeguro(String nomeArquivo) {
        String nome = (nomeArquivo == null || nomeArquivo.isBlank()) ? "arquivo" : nomeArquivo.trim();
        nome = DadosSensiveis.mascarar(nome);
        return nome.length() > 255 ? nome.substring(0, 255) : nome;
    }

    public static final List<String> TIPOS_IMPORTACAO = List.of("EXTRATO_PDF", "COMPROVANTE", "NOTA_FISCAL");

    public List<ImportacaoResumo> historicoImportacoes(Usuario usuario, List<String> tipos, int limite) {
        return importacaoRepository.listarResumos(usuario, tipos, PageRequest.of(0, limite));
    }

    public Optional<Importacao> ultimaImportacao(Usuario usuario) {
        return importacaoRepository.listarComTransacoes(usuario, PageRequest.of(0, 1)).stream().findFirst();
    }

    public Optional<Importacao> buscarImportacao(Long id, Usuario usuario) {
        return importacaoRepository.findByIdAndUsuario(id, usuario);
    }

    public List<Transacoes> transacoesDaImportacao(Importacao importacao) {
        return transacoesRepository.findByImportacaoOrderByDataGastoDescIdDesc(importacao);
    }

    private static final List<String> TIPOS_EXTRATO = List.of("EXTRATO_PDF");

    public record ResultadoApagar(int apagadas, List<String> reenviar) {
    }

    @Transactional
    public ResultadoApagar apagarImportacao(Importacao importacao) {
        List<String> reenviar = extratosParaReenviar(importacao);
        List<Long> ids = transacoesRepository.idsDaImportacao(importacao);
        if (!ids.isEmpty()) {
            transacoesRepository.soltarNotas(ids);
            transacoesRepository.soltarReembolsos(ids);
        }
        int apagadas = transacoesRepository.apagarDaImportacao(importacao);
        importacaoRepository.delete(importacao);
        return new ResultadoApagar(apagadas, reenviar);
    }

    private List<String> extratosParaReenviar(Importacao apagada) {
        LocalDate inicio = transacoesRepository.primeiraData(apagada);
        LocalDate fim = transacoesRepository.ultimaData(apagada);
        if (inicio == null) return List.of();
        Set<String> nomes = new LinkedHashSet<>();
        for (Importacao depois : importacaoRepository.findByUsuarioAndIdGreaterThanAndTipoInOrderByIdAsc(
                apagada.getUsuario(), apagada.getId(), TIPOS_EXTRATO)) {
            LocalDate deInicio = depois.getPeriodoInicio() != null ? depois.getPeriodoInicio() : transacoesRepository.primeiraData(depois);
            LocalDate deFim = depois.getPeriodoFim() != null ? depois.getPeriodoFim() : transacoesRepository.ultimaData(depois);
            if (deInicio == null || deFim == null) continue;
            boolean temDataEmComum = !deInicio.isAfter(fim) && !deFim.isBefore(inicio);
            if (temDataEmComum) nomes.add(depois.getNomeArquivo());
        }
        return new ArrayList<>(nomes);
    }

    public List<Transacoes> listarPorUsuario(Usuario usuario) {
        return transacoesRepository.findByUsuarioOrderByDataGastoDescIdDesc(usuario);
    }

    public Optional<Transacoes> buscarPorId(Long id) {
        return transacoesRepository.findById(id);
    }

    @Transactional
    public void deletar(Transacoes transacao) {
        Importacao importacao = transacao.getImportacao();
        if (transacao.getId() != null) {
            transacoesRepository.soltarNotas(List.of(transacao.getId()));
            transacoesRepository.soltarReembolsos(List.of(transacao.getId()));
        }
        transacoesRepository.delete(transacao);
        transacoesRepository.flush();
        if (importacao != null && transacoesRepository.countByImportacao(importacao) == 0) {
            importacaoRepository.delete(importacao);
        }
    }
}
