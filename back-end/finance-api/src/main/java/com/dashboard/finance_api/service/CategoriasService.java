package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.CategoriasRepository;
import com.dashboard.finance_api.repository.RegraCategorizacaoRepository;
import com.dashboard.finance_api.repository.TransacoesRepository;
import com.dashboard.finance_api.util.ErroNegocio;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class CategoriasService {
    @Autowired
    private CategoriasRepository categoriasRepository;

    @Autowired
    private TransacoesRepository transacoesRepository;

    @Autowired
    private RegraCategorizacaoRepository regraRepository;

    public Categorias salvar(Categorias categoria) {
        Optional<Categorias> categoriaExistente = categoriasRepository
                .findByUsuarioAndNomeCategoria(categoria.getUsuario(), categoria.getNomeCategoria());

        if (categoriaExistente.isPresent() && !categoriaExistente.get().getId().equals(categoria.getId())) {
            throw new ErroNegocio("categoria.ja.cadastrada");
        }

        return categoriasRepository.save(categoria);
    }

    public void exigirCorLivre(Usuario usuario, String corHex, Long idDaPropria) {
        if (corHex == null) return;
        categoriasRepository.findByUsuarioOrderByNomeCategoriaAsc(usuario).stream()
                .filter(c -> !c.getId().equals(idDaPropria) && corHex.equalsIgnoreCase(c.getCorHex()))
                .findFirst()
                .ifPresent(c -> { throw new ErroNegocio("categoria.cor.em.uso", c.getNomeCategoria()); });
    }

    public List<Categorias> listarDoUsuario(Usuario usuario) {
        return categoriasRepository.findByUsuarioOrderByNomeCategoriaAsc(usuario);
    }

    public Optional<Categorias> buscarDoUsuario(Long id, Usuario usuario) {
        return categoriasRepository.findByIdAndUsuario(id, usuario);
    }

    @Transactional
    public void deletar(Categorias categoria) {
        transacoesRepository.removerCategoria(categoria);
        regraRepository.deleteByCategoria(categoria);
        categoriasRepository.delete(categoria);
    }
}
