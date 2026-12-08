package com.dashboard.finance_api.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.RegraCategorizacao;
import com.dashboard.finance_api.entity.Usuario;

@Repository
public interface RegraCategorizacaoRepository extends JpaRepository<RegraCategorizacao, Long> {
    List<RegraCategorizacao> findByUsuario(Usuario usuario);
    Optional<RegraCategorizacao> findByUsuarioAndPadraoTexto(Usuario usuario, String padraoTexto);
    void deleteByCategoria(Categorias categoria);
}
