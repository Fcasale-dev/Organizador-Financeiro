package com.dashboard.finance_api.repository;

import com.dashboard.finance_api.entity.CodigoRecuperacao;
import com.dashboard.finance_api.entity.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CodigoRecuperacaoRepository extends JpaRepository<CodigoRecuperacao, Long> {
    Optional<CodigoRecuperacao> findByUsuarioAndCodigoHashAndUsadoEmIsNull(Usuario usuario, String codigoHash);

    long countByUsuarioAndUsadoEmIsNull(Usuario usuario);

    @Modifying
    @Query("DELETE FROM CodigoRecuperacao c WHERE c.usuario = :usuario")
    void apagarDoUsuario(@Param("usuario") Usuario usuario);
}
