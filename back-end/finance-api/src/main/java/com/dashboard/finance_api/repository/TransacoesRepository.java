package com.dashboard.finance_api.repository;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Importacao;
import com.dashboard.finance_api.entity.Transacoes;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.enums.TipoTransacao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface TransacoesRepository extends JpaRepository<Transacoes, Long> {
    @Query("""
            SELECT COUNT(t) FROM Transacoes t JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.dataGasto = :data AND t.amount = :valor AND t.tipoTransacao = :tipo
              AND i.tipo = 'COMPROVANTE'
            """)
    long contarComprovantesIguais(@Param("usuario") Usuario usuario, @Param("data") LocalDate data,
                                  @Param("valor") BigDecimal valor, @Param("tipo") TipoTransacao tipo);

    @Query("""
            SELECT COUNT(t) FROM Transacoes t JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.dataGasto = :data AND t.amount = :valor AND t.tipoTransacao = :tipo
              AND i.tipo = 'EXTRATO_PDF'
              AND t.tipoOrigem <> com.dashboard.finance_api.enums.TipoOrigem.CARTAO_CREDITO
            """)
    long contarLinhasDeExtratoIguais(@Param("usuario") Usuario usuario, @Param("data") LocalDate data,
                                     @Param("valor") BigDecimal valor, @Param("tipo") TipoTransacao tipo);

    @Query("""
            SELECT COUNT(t) FROM Transacoes t LEFT JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.dataGasto = :data AND t.amount = :valor
              AND t.descricao = :descricao AND t.tipoTransacao = :tipo AND (i IS NULL OR i.identificador IS NULL)
            """)
    long contarIguaisSemIdentificador(@Param("usuario") Usuario usuario, @Param("data") LocalDate data,
                                      @Param("valor") BigDecimal valor, @Param("descricao") String descricao,
                                      @Param("tipo") TipoTransacao tipo);

    List<Transacoes> findByUsuarioOrderByDataGastoDescIdDesc(Usuario usuario);

    List<Transacoes> findByUsuarioAndDataGastoBetweenOrderByDataGastoAscIdAsc(Usuario usuario, LocalDate inicio, LocalDate fim);

    long countByUsuarioAndDataGastoAndAmountAndDescricaoAndTipoTransacao(
            Usuario usuario, LocalDate dataGasto, BigDecimal amount, String descricao, TipoTransacao tipoTransacao);

    List<Transacoes> findByImportacaoOrderByDataGastoDescIdDesc(Importacao importacao);

    long countByImportacao(Importacao importacao);

    @Query("SELECT MIN(t.dataGasto) FROM Transacoes t WHERE t.importacao = :importacao")
    LocalDate primeiraData(@Param("importacao") Importacao importacao);

    @Query("SELECT MAX(t.dataGasto) FROM Transacoes t WHERE t.importacao = :importacao")
    LocalDate ultimaData(@Param("importacao") Importacao importacao);

    @Modifying
    @Query("DELETE FROM Transacoes t WHERE t.importacao = :importacao")
    int apagarDaImportacao(@Param("importacao") Importacao importacao);

    @Query("SELECT t.id FROM Transacoes t WHERE t.importacao = :importacao")
    List<Long> idsDaImportacao(@Param("importacao") Importacao importacao);

    @Query("""
            SELECT t FROM Transacoes t JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.amount = :valor AND t.tipoTransacao = :tipo
              AND t.dataGasto BETWEEN :de AND :ate AND i.tipo = 'NOTA_FISCAL' AND t.pagamentoId IS NULL
            """)
    List<Transacoes> notasSemPagamento(@Param("usuario") Usuario usuario, @Param("valor") BigDecimal valor,
                                       @Param("tipo") TipoTransacao tipo, @Param("de") LocalDate de,
                                       @Param("ate") LocalDate ate);

    @Query("""
            SELECT t FROM Transacoes t JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.amount = :valor AND t.tipoTransacao = :tipo
              AND t.dataGasto BETWEEN :de AND :ate AND i.tipo IN ('EXTRATO_PDF', 'COMPROVANTE')
              AND NOT EXISTS (SELECT n.id FROM Transacoes n WHERE n.pagamentoId = t.id)
            """)
    List<Transacoes> pagamentosSemNota(@Param("usuario") Usuario usuario, @Param("valor") BigDecimal valor,
                                       @Param("tipo") TipoTransacao tipo, @Param("de") LocalDate de,
                                       @Param("ate") LocalDate ate);

    @Query("""
            SELECT t FROM Transacoes t
            WHERE t.usuario = :usuario AND t.amount = :valor AND t.tipoTransacao = :tipo
              AND t.dataGasto BETWEEN :de AND :ate AND t.importacao IS NULL AND t.pagamentoId IS NULL
              AND t.tipoOrigem <> com.dashboard.finance_api.enums.TipoOrigem.DINHEIRO
            """)
    List<Transacoes> manuaisSemPagamento(@Param("usuario") Usuario usuario, @Param("valor") BigDecimal valor,
                                         @Param("tipo") TipoTransacao tipo, @Param("de") LocalDate de,
                                         @Param("ate") LocalDate ate);

    @Query("""
            SELECT t FROM Transacoes t JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.amount = :valor
              AND t.tipoTransacao = com.dashboard.finance_api.enums.TipoTransacao.SAIDA
              AND t.dataGasto BETWEEN :de AND :ate AND i.tipo IN ('EXTRATO_PDF', 'COMPROVANTE')
              AND NOT EXISTS (SELECT r.id FROM Transacoes r WHERE r.estornoDe = t.id)
            """)
    List<Transacoes> comprasSemReembolso(@Param("usuario") Usuario usuario, @Param("valor") BigDecimal valor,
                                         @Param("de") LocalDate de, @Param("ate") LocalDate ate);

    @Query("""
            SELECT t FROM Transacoes t JOIN t.importacao i
            WHERE t.usuario = :usuario AND t.amount = :valor
              AND t.tipoTransacao = com.dashboard.finance_api.enums.TipoTransacao.ENTRADA
              AND t.dataGasto BETWEEN :de AND :ate AND i.tipo IN ('EXTRATO_PDF', 'COMPROVANTE')
              AND t.estornoDe IS NULL
            """)
    List<Transacoes> reembolsosSemCompra(@Param("usuario") Usuario usuario, @Param("valor") BigDecimal valor,
                                         @Param("de") LocalDate de, @Param("ate") LocalDate ate);

    @Query("SELECT r.estornoDe FROM Transacoes r WHERE r.usuario = :usuario AND r.estornoDe IS NOT NULL")
    List<Long> comprasReembolsadas(@Param("usuario") Usuario usuario);

    @Modifying
    @Query("UPDATE Transacoes r SET r.estornoDe = NULL WHERE r.estornoDe IN :compras")
    int soltarReembolsos(@Param("compras") List<Long> compras);

    @Modifying
    @Query("UPDATE Transacoes n SET n.pagamentoId = NULL WHERE n.pagamentoId IN :pagamentos")
    int soltarNotas(@Param("pagamentos") List<Long> pagamentos);

    @Modifying
    @Query("UPDATE Transacoes t SET t.categoria = NULL WHERE t.categoria = :categoria")
    void removerCategoria(@Param("categoria") Categorias categoria);

    java.util.Optional<Transacoes> findByUsuarioAndIdCliente(Usuario usuario, String idCliente);
}
