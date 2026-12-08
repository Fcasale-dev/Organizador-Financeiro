package com.dashboard.finance_api.repository;

import com.dashboard.finance_api.entity.OrcamentoMensal;
import com.dashboard.finance_api.entity.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrcamentoMensalRepository extends JpaRepository<OrcamentoMensal, Long> {
    List<OrcamentoMensal> findByUsuarioOrderByMesAsc(Usuario usuario);
    Optional<OrcamentoMensal> findByUsuarioAndMes(Usuario usuario, String mes);
}
