package com.dashboard.finance_api.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "codigos_recuperacao")
public class CodigoRecuperacao {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "codigo_hash", nullable = false, length = 64)
    private String codigoHash;

    @Column(name = "usado_em")
    private Instant usadoEm;

    public CodigoRecuperacao() {
    }

    public CodigoRecuperacao(Usuario usuario, String codigoHash) {
        this.usuario = usuario;
        this.codigoHash = codigoHash;
    }

    public Long getId() { return id; }
    public Usuario getUsuario() { return usuario; }
    public String getCodigoHash() { return codigoHash; }
    public Instant getUsadoEm() { return usadoEm; }
    public void setUsadoEm(Instant usadoEm) { this.usadoEm = usadoEm; }
}
