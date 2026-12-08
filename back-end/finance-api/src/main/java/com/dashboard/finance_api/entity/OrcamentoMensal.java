package com.dashboard.finance_api.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "orcamentos_mensais",
        uniqueConstraints = @UniqueConstraint(columnNames = {"usuario_id", "mes"}))
public class OrcamentoMensal {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 7)
    private String mes;

    @Column(precision = 10, scale = 2)
    private BigDecimal valor;

    public OrcamentoMensal() {
    }

    public OrcamentoMensal(Usuario usuario, String mes) {
        this.usuario = usuario;
        this.mes = mes;
    }

    public Long getId() { return id; }
    public Usuario getUsuario() { return usuario; }
    public String getMes() { return mes; }
    public BigDecimal getValor() { return valor; }
    public void setValor(BigDecimal valor) { this.valor = valor; }
}
