package com.dashboard.finance_api.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Entity
@Table(name = "categorias",
        uniqueConstraints = @UniqueConstraint(columnNames = {"usuario_id", "nome_categoria"}))
public class Categorias {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @NotBlank
    @Size(max = 50)
    @Column(name = "nome_categoria", nullable = false, length = 50)
    private String nomeCategoria;

    @DecimalMin("0.00")
    @DecimalMax("99999999.99")
    @Column(name = "limite_alerta", precision = 10, scale = 2)
    private BigDecimal limiteAlerta;

    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Cor deve estar no formato #RRGGBB")
    @Column(name = "cor_hex", length = 7)
    private String corHex;

    public Categorias() {
    }

    public Categorias(Long id, String nomeCategoria, BigDecimal limiteAlerta, String corHex) {
        this.id = id;
        this.nomeCategoria = nomeCategoria;
        this.limiteAlerta = limiteAlerta;
        this.corHex = corHex;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNomeCategoria() {
        return nomeCategoria;
    }

    public void setNomeCategoria(String nomeCategoria) {
        this.nomeCategoria = nomeCategoria;
    }

    public BigDecimal getLimiteAlerta() {
        return limiteAlerta;
    }

    public void setLimiteAlerta(BigDecimal limiteAlerta) {
        this.limiteAlerta = limiteAlerta;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
    }

    public String getCorHex() {
        return corHex;
    }

    public void setCorHex(String corHex) {
        this.corHex = corHex;
    }
}
