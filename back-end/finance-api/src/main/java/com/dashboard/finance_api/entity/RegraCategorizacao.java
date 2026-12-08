package com.dashboard.finance_api.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "regras_categorizacao",
        uniqueConstraints = @UniqueConstraint(columnNames = {"usuario_id", "padrao_texto"}))
public class RegraCategorizacao {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "padrao_texto", nullable = false, length = 255)
    private String padraoTexto;

    @ManyToOne
    @JoinColumn(name = "categoria_id", nullable = false)
    private Categorias categoria;

    public RegraCategorizacao() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public String getPadraoTexto() { return padraoTexto; }
    public void setPadraoTexto(String padraoTexto) { this.padraoTexto = padraoTexto; }

    public Categorias getCategoria() { return categoria; }
    public void setCategoria(Categorias categoria) { this.categoria = categoria; }
}
