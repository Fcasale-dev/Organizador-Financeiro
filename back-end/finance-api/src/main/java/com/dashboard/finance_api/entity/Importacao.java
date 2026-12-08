package com.dashboard.finance_api.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "importacoes")
public class Importacao {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "nome_arquivo", nullable = false, length = 255)
    private String nomeArquivo;

    @Column(nullable = false, length = 20)
    private String tipo;

    @Column(name = "criada_em", nullable = false)
    private Instant criadaEm;

    @JsonIgnore
    @Column(name = "hash_arquivo", length = 64)
    private String hashArquivo;

    @JsonIgnore
    @Column(name = "identificador", length = 100)
    private String identificador;

    @JsonIgnore
    @Column(name = "periodo_inicio")
    private LocalDate periodoInicio;

    @JsonIgnore
    @Column(name = "periodo_fim")
    private LocalDate periodoFim;

    public Importacao() {
    }

    public Importacao(Usuario usuario, String nomeArquivo, String tipo) {
        this.usuario = usuario;
        this.nomeArquivo = nomeArquivo;
        this.tipo = tipo;
        this.criadaEm = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public String getNomeArquivo() { return nomeArquivo; }
    public void setNomeArquivo(String nomeArquivo) { this.nomeArquivo = nomeArquivo; }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public Instant getCriadaEm() { return criadaEm; }
    public void setCriadaEm(Instant criadaEm) { this.criadaEm = criadaEm; }

    public String getHashArquivo() { return hashArquivo; }
    public void setHashArquivo(String hashArquivo) { this.hashArquivo = hashArquivo; }

    public String getIdentificador() { return identificador; }
    public void setIdentificador(String identificador) { this.identificador = identificador; }

    public LocalDate getPeriodoInicio() { return periodoInicio; }
    public void setPeriodoInicio(LocalDate periodoInicio) { this.periodoInicio = periodoInicio; }

    public LocalDate getPeriodoFim() { return periodoFim; }
    public void setPeriodoFim(LocalDate periodoFim) { this.periodoFim = periodoFim; }
}
