package com.dashboard.finance_api.resource;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.util.ErroNegocio;
import com.dashboard.finance_api.util.Mensagens;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import com.dashboard.finance_api.service.CategoriasService;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/categorias")
public class CategoriasResource {
    @Autowired
    private CategoriasService categoriasService;

    @Autowired
    private Mensagens mensagens;

    private Usuario usuarioLogado() {
        return (Usuario) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    @GetMapping
    public ResponseEntity<List<Categorias>> listarTodas() {
        List<Categorias> categorias = categoriasService.listarDoUsuario(usuarioLogado());
        return ResponseEntity.ok(categorias);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id) {
        Optional<Categorias> categoria = categoriasService.buscarDoUsuario(id, usuarioLogado());
        if (categoria.isPresent()) {
            return ResponseEntity.ok(categoria.get());
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("categoria.nao.encontrada"));
    }

    @PostMapping
    public ResponseEntity<?> criar(@Valid @RequestBody Categorias categoria) {
        try {
            categoria.setId(null);
            categoria.setUsuario(usuarioLogado());
            categoriasService.exigirCorLivre(categoria.getUsuario(), categoria.getCorHex(), null);
            Categorias novaCategoria = categoriasService.salvar(categoria);
            return ResponseEntity.status(HttpStatus.CREATED).body(novaCategoria);
        } catch (ErroNegocio e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(mensagens.get(e));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deletar(@PathVariable Long id) {
        Optional<Categorias> categoria = categoriasService.buscarDoUsuario(id, usuarioLogado());
        if (categoria.isPresent()) {
            categoriasService.deletar(categoria.get());
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("categoria.nao.encontrada"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> atualizar(@PathVariable Long id, @Valid @RequestBody Categorias categoria) {
        Optional<Categorias> existente = categoriasService.buscarDoUsuario(id, usuarioLogado());
        if (existente.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mensagens.get("categoria.nao.encontrada"));
        }

        Categorias cat = existente.get();
        try {
            boolean trocouCor = categoria.getCorHex() != null && !categoria.getCorHex().equalsIgnoreCase(cat.getCorHex());
            if (trocouCor) categoriasService.exigirCorLivre(cat.getUsuario(), categoria.getCorHex(), cat.getId());
            cat.setNomeCategoria(categoria.getNomeCategoria());
            cat.setLimiteAlerta(categoria.getLimiteAlerta());
            cat.setCorHex(categoria.getCorHex());
            return ResponseEntity.ok(categoriasService.salvar(cat));
        } catch (ErroNegocio e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(mensagens.get(e));
        }
    }
}
