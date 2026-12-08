-- Banco como era antes da migração 001 (reconstruído: schema.sql sem o que a 001..010 acrescentam).
-- Só para o testar-migracoes.sh; dados fictícios para as migrações rodarem com linhas de verdade.

CREATE TABLE usuarios (
    id    BIGINT       NOT NULL AUTO_INCREMENT,
    nome  VARCHAR(100) NOT NULL,
    email VARCHAR(100) NOT NULL,
    senha VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_usuarios_email UNIQUE (email)
);

CREATE TABLE categorias (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    nome_categoria VARCHAR(50)   NOT NULL,
    limite_alerta  DECIMAL(10,2) NULL,
    cor_hex        VARCHAR(7)    NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_categorias_nome UNIQUE (nome_categoria)
);

CREATE TABLE transacoes (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    usuario_id     BIGINT        NOT NULL,
    categoria_id   BIGINT        NULL,
    descricao      VARCHAR(255)  NOT NULL,
    amount         DECIMAL(10,2) NOT NULL,
    data_gasto     DATE          NOT NULL,
    tipo_transacao VARCHAR(10)   NOT NULL,
    tipo_origem    VARCHAR(20)   NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_transacoes_usuario_data (usuario_id, data_gasto),
    CONSTRAINT fk_transacoes_usuario   FOREIGN KEY (usuario_id)   REFERENCES usuarios (id),
    CONSTRAINT fk_transacoes_categoria FOREIGN KEY (categoria_id) REFERENCES categorias (id)
);

CREATE TABLE regras_categorizacao (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    usuario_id   BIGINT       NOT NULL,
    padrao_texto VARCHAR(255) NOT NULL,
    categoria_id BIGINT       NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_regras_usuario_padrao UNIQUE (usuario_id, padrao_texto),
    CONSTRAINT fk_regras_usuario   FOREIGN KEY (usuario_id)   REFERENCES usuarios (id),
    CONSTRAINT fk_regras_categoria FOREIGN KEY (categoria_id) REFERENCES categorias (id)
);

INSERT INTO usuarios (id, nome, email, senha) VALUES
    (1, 'Alice Ficticia', 'alice@teste.local', 'hash-ficticio'),
    (2, 'Bruno Ficticio', 'bruno@teste.local', 'hash-ficticio');
INSERT INTO categorias (id, nome_categoria, limite_alerta, cor_hex) VALUES
    (1, 'Mercado', 500.00, '#22aa55'),
    (2, 'Casa', NULL, '#3366cc');
INSERT INTO transacoes (usuario_id, categoria_id, descricao, amount, data_gasto, tipo_transacao, tipo_origem) VALUES
    (1, 1, 'MERCADO FICTICIO', 120.00, '2025-01-08', 'SAIDA', 'PIX'),
    (2, 1, 'MERCADO FICTICIO', 80.00, '2025-01-09', 'SAIDA', 'PIX'),
    (2, 2, 'ALUGUEL FICTICIO', 900.00, '2025-01-10', 'SAIDA', 'BOLETO');
INSERT INTO regras_categorizacao (usuario_id, padrao_texto, categoria_id) VALUES
    (1, 'MERCADO FICTICIO', 1),
    (2, 'ALUGUEL FICTICIO', 2);
