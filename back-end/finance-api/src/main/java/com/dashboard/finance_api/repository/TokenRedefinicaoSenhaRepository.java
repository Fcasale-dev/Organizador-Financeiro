package com.dashboard.finance_api.repository;

import com.dashboard.finance_api.entity.TokenRedefinicaoSenha;
import com.dashboard.finance_api.entity.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TokenRedefinicaoSenhaRepository extends JpaRepository<TokenRedefinicaoSenha, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TokenRedefinicaoSenha> findByTokenHash(String tokenHash);

    @Modifying
    @Query("DELETE FROM TokenRedefinicaoSenha t WHERE t.usuario = :usuario")
    void apagarDoUsuario(@Param("usuario") Usuario usuario);
}
