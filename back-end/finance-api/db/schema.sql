-- =====================================================================================
-- Criação do banco do zero (instalação nova). Para um banco ANTIGO já existente, use
-- db/migracoes/001_categorias_por_usuario.sql em vez deste arquivo.
--
-- Rodar:  mysql -u root -p < db/schema.sql      (ou abrir no Workbench e executar)
-- Os usuários NÃO são criados aqui: a API cria na primeira subida, com nome/e-mail/senha
-- das variáveis DEFAULT_USER*_ (senha já criptografada com BCrypt).
-- =====================================================================================

CREATE DATABASE IF NOT EXISTS dashboard CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE dashboard;

CREATE TABLE usuarios (
    id    BIGINT       NOT NULL AUTO_INCREMENT,
    nome  VARCHAR(100) NOT NULL,
    email VARCHAR(100) NOT NULL,
    senha VARCHAR(255) NOT NULL,
    -- Orçamento do mês; NULL = usar a soma dos limites das categorias
    orcamento_mensal DECIMAL(10,2) NULL,
    -- Incrementada a cada troca de senha: invalida os logins abertos em outros aparelhos
    versao_token     INT           NOT NULL DEFAULT 0,
    -- Idioma das telas e mensagens: 'pt-BR' ou 'en'
    idioma           VARCHAR(5)    NOT NULL DEFAULT 'pt-BR',
    -- Verificação em duas etapas: segredo do app autenticador cifrado (AES-GCM, chave fora do banco),
    -- se está ligada e o último intervalo de 30 s usado (o mesmo código não vale duas vezes)
    totp_segredo      VARCHAR(255) NULL,
    totp_ativo        BOOLEAN      NOT NULL DEFAULT FALSE,
    totp_ultimo_passo BIGINT       NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_usuarios_email UNIQUE (email)
);

-- Cada usuário tem as próprias categorias; o nome só precisa ser único dentro do mesmo usuário
CREATE TABLE categorias (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    usuario_id     BIGINT        NOT NULL,
    nome_categoria VARCHAR(50)   NOT NULL,
    limite_alerta  DECIMAL(10,2) NULL,
    cor_hex        VARCHAR(7)    NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_categorias_usuario_nome UNIQUE (usuario_id, nome_categoria),
    CONSTRAINT fk_categorias_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);

-- Cada upload que gerou transações; permite ver e desfazer o último upload
CREATE TABLE importacoes (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    usuario_id   BIGINT       NOT NULL,
    nome_arquivo VARCHAR(255) NOT NULL,
    tipo         VARCHAR(20)  NOT NULL,
    criada_em    DATETIME(6)  NOT NULL,
    -- Só comprovante/nota: SHA-256 do arquivo e código único do documento (ID do PIX, autenticação
    -- do boleto, chave da nota), para não confundir dois pagamentos iguais e legítimos
    hash_arquivo  CHAR(64)     NULL,
    identificador VARCHAR(100) NULL,
    -- Só extrato: primeira e última data do arquivo (contando linhas que já existiam), para avisar
    -- quais extratos reenviar quando um upload com datas em comum é apagado
    periodo_inicio DATE NULL,
    periodo_fim    DATE NULL,
    PRIMARY KEY (id),
    INDEX idx_importacoes_usuario_data (usuario_id, criada_em),
    INDEX idx_importacoes_usuario_hash (usuario_id, hash_arquivo),
    INDEX idx_importacoes_usuario_identificador (usuario_id, identificador),
    CONSTRAINT fk_importacoes_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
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
    -- PENDENTE: lida pela IA, aguardando revisão; CONFIRMADA: entra nos totais
    status         VARCHAR(10)   NOT NULL DEFAULT 'CONFIRMADA',
    -- Upload de origem (NULL = lançamento manual)
    importacao_id  BIGINT        NULL,
    -- Só em nota fiscal: transação que pagou a compra (linha do extrato/fatura ou comprovante).
    -- Preenchido = a compra conta pela linha do pagamento e a nota fica fora dos totais (migração 009)
    pagamento_id   BIGINT        NULL,
    -- Só em reembolso (estorno/devolução): compra que ele devolve. Preenchido = os dois se anulam e
    -- ficam fora dos totais (migração 010)
    estorno_de     BIGINT        NULL,
    -- Só em gasto lançado offline: código gerado no aparelho; reenvio não duplica (migração 012)
    id_cliente     CHAR(36)      NULL,
    PRIMARY KEY (id),
    -- Listagem por usuário ordenada por data e checagem de duplicados nas importações
    INDEX idx_transacoes_usuario_data (usuario_id, data_gasto),
    CONSTRAINT uk_transacoes_usuario_id_cliente UNIQUE (usuario_id, id_cliente),
    CONSTRAINT fk_transacoes_usuario   FOREIGN KEY (usuario_id)   REFERENCES usuarios (id),
    CONSTRAINT fk_transacoes_categoria FOREIGN KEY (categoria_id) REFERENCES categorias (id),
    CONSTRAINT fk_transacoes_importacao FOREIGN KEY (importacao_id) REFERENCES importacoes (id),
    CONSTRAINT fk_transacoes_pagamento FOREIGN KEY (pagamento_id) REFERENCES transacoes (id) ON DELETE SET NULL,
    CONSTRAINT fk_transacoes_estorno FOREIGN KEY (estorno_de) REFERENCES transacoes (id) ON DELETE SET NULL
);

-- Regras "descrição -> categoria" aprendidas quando o usuário categoriza uma transação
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

-- Orçamento definido em cada mês ('YYYY-MM'). Vale do mês em que foi definido em diante, até ser
-- trocado: o orçamento de um mês é o da linha mais recente com mes <= esse mês.
-- valor NULL = a partir deste mês, usar a soma dos limites das categorias.
-- Só o mês atual pode ser definido; os meses passados ficam como estavam.
CREATE TABLE orcamentos_mensais (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    usuario_id BIGINT        NOT NULL,
    mes        CHAR(7)       NOT NULL,
    valor      DECIMAL(10,2) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_orcamentos_usuario_mes UNIQUE (usuario_id, mes),
    CONSTRAINT fk_orcamentos_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);

-- Links de "Esqueceu a senha?": só o hash SHA-256 do token, uso único, expira em 30 minutos
CREATE TABLE tokens_redefinicao_senha (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    usuario_id BIGINT      NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    expira_em  DATETIME(6) NOT NULL,
    usado_em   DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_tokens_redefinicao_hash UNIQUE (token_hash),
    CONSTRAINT fk_tokens_redefinicao_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);

-- Códigos de recuperação da verificação em duas etapas: só o hash SHA-256, cada um vale uma vez
CREATE TABLE codigos_recuperacao (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    usuario_id  BIGINT      NOT NULL,
    codigo_hash CHAR(64)    NOT NULL,
    usado_em    DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_codigos_recuperacao_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id)
);
