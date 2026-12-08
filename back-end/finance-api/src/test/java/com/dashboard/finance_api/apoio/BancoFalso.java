package com.dashboard.finance_api.apoio;

import com.dashboard.finance_api.entity.Importacao;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.dashboard.finance_api.repository.ImportacaoRepository;
import com.dashboard.finance_api.repository.TransacoesRepository;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.service.RegraCategorizacaoService;
import com.dashboard.finance_api.service.TransacoesService;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BancoFalso {

    public final List<Transacoes> transacoes = new ArrayList<>();
    public final List<Importacao> importacoes = new ArrayList<>();
    public final Usuario usuario = new Usuario();
    public final TransacoesService service = new TransacoesService();
    private long proximoId = 1;
    private long proximoIdTransacao = 1000;

    public BancoFalso() {
        TransacoesRepository tr = mock(TransacoesRepository.class);
        ImportacaoRepository ir = mock(ImportacaoRepository.class);

        when(tr.save(any())).thenAnswer(i -> {
            Transacoes t = i.getArgument(0);
            t.setUsuario(usuario);
            if (t.getId() == null) t.setId(proximoIdTransacao++);
            if (transacoes.stream().noneMatch(outra -> outra == t)) transacoes.add(t);
            return t;
        });
        when(ir.save(any())).thenAnswer(i -> {
            Importacao im = i.getArgument(0);
            if (im.getId() == null) {
                im.setId(proximoId++);
                importacoes.add(im);
            }
            return im;
        });
        doAnswer(i -> importacoes.remove((Importacao) i.getArgument(0))).when(ir).delete(any());

        when(tr.countByUsuarioAndDataGastoAndAmountAndDescricaoAndTipoTransacao(any(), any(), any(), any(), any())).thenAnswer(i ->
                transacoes.stream().filter(t -> mesma(t, i.getArgument(1), i.getArgument(2), i.getArgument(4))
                        && t.getDescricao().equals(i.getArgument(3))).count());
        when(tr.contarIguaisSemIdentificador(any(), any(), any(), any(), any())).thenAnswer(i ->
                transacoes.stream().filter(t -> (t.getImportacao() == null || t.getImportacao().getIdentificador() == null)
                        && mesma(t, i.getArgument(1), i.getArgument(2), i.getArgument(4))
                        && t.getDescricao().equals(i.getArgument(3))).count());
        when(tr.contarComprovantesIguais(any(), any(), any(), any())).thenAnswer(i ->
                transacoes.stream().filter(t -> t.getImportacao() != null && "COMPROVANTE".equals(t.getImportacao().getTipo())
                        && mesma(t, i.getArgument(1), i.getArgument(2), i.getArgument(3))).count());
        when(tr.contarLinhasDeExtratoIguais(any(), any(), any(), any())).thenAnswer(i ->
                transacoes.stream().filter(t -> t.getImportacao() != null && t.getImportacao().getTipo().startsWith("EXTRATO")
                        && t.getTipoOrigem() != TipoOrigem.CARTAO_CREDITO
                        && mesma(t, i.getArgument(1), i.getArgument(2), i.getArgument(3))).count());
        when(tr.apagarDaImportacao(any())).thenAnswer(i -> {
            List<Transacoes> dela = daImportacao(i.getArgument(0));
            transacoes.removeAll(dela);
            return dela.size();
        });
        when(tr.findByImportacaoOrderByDataGastoDescIdDesc(any())).thenAnswer(i -> daImportacao(i.getArgument(0)));
        when(tr.idsDaImportacao(any())).thenAnswer(i -> daImportacao(i.getArgument(0)).stream().map(Transacoes::getId).toList());

        when(tr.notasSemPagamento(any(), any(), any(), any(), any())).thenAnswer(i -> transacoes.stream()
                .filter(t -> t.getImportacao() != null && "NOTA_FISCAL".equals(t.getImportacao().getTipo())
                        && t.getPagamentoId() == null
                        && valorTipoEData(t, i.getArgument(1), i.getArgument(2), i.getArgument(3), i.getArgument(4)))
                .toList());
        when(tr.pagamentosSemNota(any(), any(), any(), any(), any())).thenAnswer(i -> transacoes.stream()
                .filter(t -> t.getImportacao() != null
                        && List.of("EXTRATO_PDF", "COMPROVANTE").contains(t.getImportacao().getTipo())
                        && transacoes.stream().noneMatch(n -> n.getPagamentoId() != null && n.getPagamentoId().equals(t.getId()))
                        && valorTipoEData(t, i.getArgument(1), i.getArgument(2), i.getArgument(3), i.getArgument(4)))
                .toList());
        when(tr.manuaisSemPagamento(any(), any(), any(), any(), any())).thenAnswer(i -> transacoes.stream()
                .filter(t -> t.getImportacao() == null && t.getPagamentoId() == null
                        && t.getTipoOrigem() != TipoOrigem.DINHEIRO
                        && valorTipoEData(t, i.getArgument(1), i.getArgument(2), i.getArgument(3), i.getArgument(4)))
                .toList());
        when(tr.comprasSemReembolso(any(), any(), any(), any())).thenAnswer(i -> transacoes.stream()
                .filter(t -> importadaDeExtrato(t) && t.getPagamentoId() == null
                        && transacoes.stream().noneMatch(r -> Objects.equals(r.getEstornoDe(), t.getId()))
                        && valorTipoEData(t, i.getArgument(1), TipoTransacao.SAIDA, i.getArgument(2), i.getArgument(3)))
                .toList());
        when(tr.reembolsosSemCompra(any(), any(), any(), any())).thenAnswer(i -> transacoes.stream()
                .filter(t -> importadaDeExtrato(t) && t.getEstornoDe() == null
                        && valorTipoEData(t, i.getArgument(1), TipoTransacao.ENTRADA, i.getArgument(2), i.getArgument(3)))
                .toList());
        when(tr.soltarReembolsos(any())).thenAnswer(i -> {
            Collection<?> compras = i.getArgument(0);
            List<Transacoes> ligados = transacoes.stream().filter(r -> r.getEstornoDe() != null && compras.contains(r.getEstornoDe())).toList();
            ligados.forEach(r -> r.setEstornoDe(null));
            return ligados.size();
        });
        when(tr.soltarNotas(any())).thenAnswer(i -> {
            Collection<?> pagamentos = i.getArgument(0);
            List<Transacoes> ligadas = transacoes.stream().filter(n -> n.getPagamentoId() != null && pagamentos.contains(n.getPagamentoId())).toList();
            ligadas.forEach(n -> n.setPagamentoId(null));
            return ligadas.size();
        });
        doAnswer(i -> transacoes.remove((Transacoes) i.getArgument(0))).when(tr).delete(any());
        when(tr.findByUsuarioOrderByDataGastoDescIdDesc(any())).thenAnswer(i -> new ArrayList<>(transacoes));
        when(tr.saveAll(any())).thenAnswer(i -> {
            List<Transacoes> salvas = new ArrayList<>();
            for (Object t : (Iterable<?>) i.getArgument(0)) salvas.add(tr.save((Transacoes) t));
            return salvas;
        });

        when(tr.primeiraData(any())).thenAnswer(i -> daImportacao(i.getArgument(0)).stream()
                .map(Transacoes::getDataGasto).min(Comparator.naturalOrder()).orElse(null));
        when(tr.ultimaData(any())).thenAnswer(i -> daImportacao(i.getArgument(0)).stream()
                .map(Transacoes::getDataGasto).max(Comparator.naturalOrder()).orElse(null));

        when(ir.existeComIdentificador(any(), any())).thenAnswer(i -> transacoes.stream()
                .anyMatch(t -> t.getImportacao() != null && Objects.equals(i.getArgument(1), t.getImportacao().getIdentificador())));
        when(ir.existeComHash(any(), any())).thenAnswer(i -> transacoes.stream()
                .anyMatch(t -> t.getImportacao() != null && Objects.equals(i.getArgument(1), t.getImportacao().getHashArquivo())));
        when(ir.findByUsuarioAndIdGreaterThanAndTipoInOrderByIdAsc(any(), any(), any())).thenAnswer(i -> importacoes.stream()
                .filter(im -> im.getId() > (Long) i.getArgument(1) && ((Collection<?>) i.getArgument(2)).contains(im.getTipo()))
                .toList());

        ReflectionTestUtils.setField(service, "transacoesRepository", tr);
        ReflectionTestUtils.setField(service, "importacaoRepository", ir);
        ReflectionTestUtils.setField(service, "usuarioRepository", mock(UsuarioRepository.class));
        ReflectionTestUtils.setField(service, "regraCategorizacaoService", mock(RegraCategorizacaoService.class));
    }

    private static boolean mesma(Transacoes t, Object data, Object valor, Object tipo) {
        return t.getDataGasto().equals(data) && t.getAmount().compareTo((BigDecimal) valor) == 0 && t.getTipoTransacao() == tipo;
    }

    private static boolean importadaDeExtrato(Transacoes t) {
        return t.getImportacao() != null && List.of("EXTRATO_PDF", "COMPROVANTE").contains(t.getImportacao().getTipo());
    }

    private static boolean valorTipoEData(Transacoes t, Object valor, Object tipo, Object de, Object ate) {
        return t.getAmount().compareTo((BigDecimal) valor) == 0 && t.getTipoTransacao() == tipo
                && !t.getDataGasto().isBefore((LocalDate) de) && !t.getDataGasto().isAfter((LocalDate) ate);
    }

    public List<Transacoes> daImportacao(Importacao importacao) {
        return transacoes.stream().filter(t -> t.getImportacao() == importacao).toList();
    }

    public Importacao importacao(String nomeArquivo) {
        return importacoes.stream().filter(i -> i.getNomeArquivo().equals(nomeArquivo))
                .reduce((primeira, segunda) -> segunda).orElseThrow();
    }

    public static Transacoes tx(String data, String descricao, String valor, TipoTransacao tipo, TipoOrigem origem) {
        Transacoes t = new Transacoes();
        t.setDataGasto(LocalDate.parse(data));
        t.setDescricao(descricao);
        t.setAmount(new BigDecimal(valor));
        t.setTipoTransacao(tipo);
        t.setTipoOrigem(origem);
        t.setStatus(StatusTransacao.CONFIRMADA);
        return t;
    }

    public static List<Transacoes> extrato(String... linhas) {
        List<Transacoes> lista = new ArrayList<>();
        for (String linha : linhas) {
            String[] p = linha.split(";");
            lista.add(tx(p[0], p[1], p[2], TipoTransacao.SAIDA, TipoOrigem.CONTA_BANCARIA));
        }
        return lista;
    }
}
