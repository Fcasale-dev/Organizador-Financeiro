package com.dashboard.finance_api.entity;

import com.dashboard.finance_api.enums.StatusTransacao;
import com.dashboard.finance_api.enums.TipoOrigem;
import com.dashboard.finance_api.enums.TipoTransacao;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "transacoes")
public class Transacoes {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne
    @JoinColumn(name = "categoria_id")
    private Categorias categoria;

    @Column(nullable = false, length = 255)
    private String descricao;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "data_gasto", nullable = false)
    private LocalDate dataGasto;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_transacao", nullable = false, length = 10)
    private TipoTransacao tipoTransacao;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_origem", nullable = false, length = 20)
    private TipoOrigem tipoOrigem;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StatusTransacao status;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "importacao_id")
    private Importacao importacao;

    @Column(name = "pagamento_id")
    private Long pagamentoId;

    @Column(name = "estorno_de")
    private Long estornoDe;

    @JsonIgnore
    @Column(name = "id_cliente", length = 36)
    private String idCliente;

    @Transient
    @JsonIgnore
    private String identificadorDocumento;

    @Transient
    private boolean possivelDuplicada;

    public Transacoes() {
    }

    public String getIdentificadorDocumento() { return identificadorDocumento; }
    public void setIdentificadorDocumento(String identificadorDocumento) { this.identificadorDocumento = identificadorDocumento; }

    public boolean isPossivelDuplicada() { return possivelDuplicada; }
    public void setPossivelDuplicada(boolean possivelDuplicada) { this.possivelDuplicada = possivelDuplicada; }

    public Transacoes(Long id, Usuario usuario, Categorias categoria, String descricao, BigDecimal amount, LocalDate dataGasto, TipoTransacao tipoTransacao, TipoOrigem tipoOrigem) {
        this.id = id;
        this.usuario = usuario;
        this.categoria = categoria;
        this.descricao = descricao;
        this.amount = amount;
        this.dataGasto = dataGasto;
        this.tipoTransacao = tipoTransacao;
        this.tipoOrigem = tipoOrigem;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
    }

    public Categorias getCategoria() {
        return categoria;
    }

    public void setCategoria(Categorias categoria) {
        this.categoria = categoria;
    }

    public String getDescricao() {
        return descricao;
    }

    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getDataGasto() {
        return dataGasto;
    }

    public void setDataGasto(LocalDate dataGasto) {
        this.dataGasto = dataGasto;
    }

    public TipoTransacao getTipoTransacao() {
        return tipoTransacao;
    }

    public void setTipoTransacao(TipoTransacao tipoTransacao) {
        this.tipoTransacao = tipoTransacao;
    }

    public TipoOrigem getTipoOrigem() {
        return tipoOrigem;
    }

    public void setTipoOrigem(TipoOrigem tipoOrigem) {
        this.tipoOrigem = tipoOrigem;
    }

    public StatusTransacao getStatus() {
        return status;
    }

    public void setStatus(StatusTransacao status) {
        this.status = status;
    }

    public Long getPagamentoId() {
        return pagamentoId;
    }

    public void setPagamentoId(Long pagamentoId) {
        this.pagamentoId = pagamentoId;
    }

    public Long getEstornoDe() {
        return estornoDe;
    }

    public void setEstornoDe(Long estornoDe) {
        this.estornoDe = estornoDe;
    }

    @com.fasterxml.jackson.annotation.JsonProperty(value = "manual", access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public boolean isManual() {
        return importacao == null;
    }

    public Importacao getImportacao() {
        return importacao;
    }

    public void setImportacao(Importacao importacao) {
        this.importacao = importacao;
    }

    public String getIdCliente() { return idCliente; }
    public void setIdCliente(String idCliente) { this.idCliente = idCliente; }
}
