package com.dashboard.finance_api.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "usuarios")
public class Usuario {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String nome;

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(nullable = false, length = 255)
    private String senha;

    @Column(name = "orcamento_mensal", precision = 10, scale = 2)
    private BigDecimal orcamentoMensal;

    @JsonIgnore
    @Column(name = "versao_token", nullable = false)
    private int versaoToken;

    @Column(nullable = false, length = 5)
    private String idioma = "pt-BR";

    @JsonIgnore
    @Column(name = "totp_segredo", length = 255)
    private String totpSegredo;

    @Column(name = "totp_ativo", nullable = false)
    private boolean totpAtivo;

    @JsonIgnore
    @Column(name = "totp_ultimo_passo")
    private Long totpUltimoPasso;

    public Usuario() {
    }

    public Usuario(Long id, String nome, String email, String senha) {
        this.id = id;
        this.nome = nome;
        this.email = email;
        this.senha = senha;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getSenha() {
        return senha;
    }

    public void setSenha(String senha) {
        this.senha = senha;
    }

    public BigDecimal getOrcamentoMensal() {
        return orcamentoMensal;
    }

    public void setOrcamentoMensal(BigDecimal orcamentoMensal) {
        this.orcamentoMensal = orcamentoMensal;
    }

    public int getVersaoToken() {
        return versaoToken;
    }

    public void setVersaoToken(int versaoToken) {
        this.versaoToken = versaoToken;
    }

    public String getIdioma() {
        return idioma;
    }

    public void setIdioma(String idioma) {
        this.idioma = idioma;
    }

    public String getTotpSegredo() { return totpSegredo; }
    public void setTotpSegredo(String totpSegredo) { this.totpSegredo = totpSegredo; }
    public boolean isTotpAtivo() { return totpAtivo; }
    public void setTotpAtivo(boolean totpAtivo) { this.totpAtivo = totpAtivo; }
    public Long getTotpUltimoPasso() { return totpUltimoPasso; }
    public void setTotpUltimoPasso(Long totpUltimoPasso) { this.totpUltimoPasso = totpUltimoPasso; }
}
