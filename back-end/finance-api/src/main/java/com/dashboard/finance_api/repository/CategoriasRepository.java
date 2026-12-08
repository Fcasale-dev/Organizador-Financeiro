package com.dashboard.finance_api.repository;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CategoriasRepository extends JpaRepository<Categorias, Long> {
    List<Categorias> findByUsuarioOrderByNomeCategoriaAsc(Usuario usuario);

    Optional<Categorias> findByIdAndUsuario(Long id, Usuario usuario);

    Optional<Categorias> findByUsuarioAndNomeCategoria(Usuario usuario, String nomeCategoria);
}
