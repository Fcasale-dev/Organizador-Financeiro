package com.dashboard.finance_api.repository;

import com.dashboard.finance_api.dto.ImportacaoResumo;
import com.dashboard.finance_api.entity.Importacao;
import com.dashboard.finance_api.entity.Usuario;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ImportacaoRepository extends JpaRepository<Importacao, Long> {
    @Query("""
            SELECT i FROM Importacao i
            WHERE i.usuario = :usuario AND EXISTS (SELECT 1 FROM Transacoes t WHERE t.importacao = i)
            ORDER BY i.criadaEm DESC, i.id DESC
            """)
    List<Importacao> listarComTransacoes(@Param("usuario") Usuario usuario, Pageable pagina);
    Optional<Importacao> findByIdAndUsuario(Long id, Usuario usuario);

    List<Importacao> findByUsuarioAndIdGreaterThanAndTipoInOrderByIdAsc(Usuario usuario, Long id, Collection<String> tipos);

    @Query("SELECT COUNT(t) > 0 FROM Transacoes t WHERE t.importacao.usuario = :usuario AND t.importacao.hashArquivo = :hash")
    boolean existeComHash(@Param("usuario") Usuario usuario, @Param("hash") String hash);

    @Query("SELECT COUNT(t) > 0 FROM Transacoes t WHERE t.importacao.usuario = :usuario AND t.importacao.identificador = :identificador")
    boolean existeComIdentificador(@Param("usuario") Usuario usuario, @Param("identificador") String identificador);

    @Query("""
            SELECT new com.dashboard.finance_api.dto.ImportacaoResumo(i.id, i.nomeArquivo, i.tipo, i.criadaEm, COUNT(t),
                   MIN(t.dataGasto), MAX(t.dataGasto),
                   SUM(CASE WHEN t.tipoOrigem = com.dashboard.finance_api.enums.TipoOrigem.CARTAO_CREDITO THEN 1L ELSE 0L END))
            FROM Importacao i LEFT JOIN Transacoes t ON t.importacao = i
            WHERE i.usuario = :usuario AND i.tipo IN :tipos
            GROUP BY i.id, i.nomeArquivo, i.tipo, i.criadaEm
            HAVING COUNT(t) > 0
            ORDER BY i.criadaEm DESC, i.id DESC
            """)
    List<ImportacaoResumo> listarResumos(@Param("usuario") Usuario usuario,
                                         @Param("tipos") Collection<String> tipos,
                                         Pageable pagina);
}
