# Banco de dados: instalar, atualizar e fazer backup

O projeto roda em dois PCs com bancos **separados**: o do trabalho (Ubuntu, MySQL pelo terminal) e o de casa (Windows, MySQL Workbench). Os dados **não se sincronizam sozinhos**: o que você lança em um não aparece no outro. Para levar os dados de um PC para o outro, faça um backup em um e restaure no outro (seção 4).

---

## 1. PC de casa (Windows) — primeira vez

1. Instale o **MySQL Server 8** e o **MySQL Workbench** (o instalador do MySQL oferece os dois) e o **JDK 21**.
2. No Workbench, conecte como `root` e crie o banco: **File > Open SQL Script…** → `db/schema.sql` → botão do raio (⚡ *Execute*). Ele já cria o banco `dashboard` com todas as tabelas e colunas atuais (não precisa rodar as migrações).
3. Crie o usuário que a API usa (o mesmo `DB_USER` / `DB_PASSWORD` do `.env`). Numa aba nova de SQL:
   ```sql
   CREATE USER 'organizador'@'localhost' IDENTIFIED BY 'troque-esta-senha';
   GRANT SELECT, INSERT, UPDATE, DELETE ON dashboard.* TO 'organizador'@'localhost';
   ```
4. Copie `back-end/finance-api/.env.exemplo` para `.env` e preencha (use o usuário e a senha do passo 3).
5. Suba a API: dois cliques em `back-end/finance-api/iniciar-api-windows.bat`. Na primeira vez ele baixa o Maven (precisa de internet). No Windows **não** precisa do `chmod +x mvnw`.
6. Abra o front como aqui (Live Server do VS Code na pasta do projeto).

> Se for levar os dados do trabalho para casa, pule o passo 2 e restaure um backup (seção 4): ele já cria o banco com tudo.

## 2. Atualizar um banco que já existe (migrações)

Quando uma mudança no projeto precisa de coluna ou tabela nova, ela vem como um arquivo em `db/migracoes/` (numerados: `007_...`, `008_...`). Cada um roda **uma vez só**, em ordem, em **cada** banco (trabalho e casa).

- **Linux:** `sudo mysql dashboard < db/migracoes/008_periodo_da_importacao.sql`
- **Windows (Workbench):** **File > Open SQL Script…** → escolha o arquivo → ⚡ *Execute*. Confira que o banco `dashboard` está selecionado (duplo clique nele na lista *Schemas*, à esquerda, fica em negrito).

Se esquecer uma migração, a API sobe mas os uploads dão erro (foi o que aconteceu com a 007 e a 008). Banco criado pelo `schema.sql` atual já vem com todas elas.

Ao criar uma migração nova, faça a mesma mudança no `schema.sql`. O `./testar-migracoes.sh` (e o pipeline) confere se os dois caminhos dão o mesmo banco, usando um MySQL descartável e dados fictícios.

Para saber se a 008 já foi aplicada, rode `SHOW COLUMNS FROM dashboard.importacoes;` e procure `periodo_inicio`.

## 3. Backup

O backup é um arquivo `.sql` com estrutura e dados. Guarde uma cópia **fora do PC** (pen drive, nuvem): se o disco der problema, é ele que salva os dados.

- **Linux:** `db/backup/backup-linux.sh` (salva em `~/backups-organizador`) ou `db/backup/backup-linux.sh /media/usuario/NOME-DO-PENDRIVE`.
- **Windows:** dois cliques em `db\backup\backup-windows.bat` (salva em `Documentos\backups-organizador`). Ele pede o usuário e a senha do MySQL (os mesmos do Workbench). Para salvar no pen drive: abra o Prompt de Comando na pasta e rode `backup-windows.bat E:\` (troque `E:` pela letra do pen drive).
- **Pelo Workbench (sem script):** **Server > Data Export** → marque `dashboard` → *Export to Self-Contained File* → marque *Include Create Schema* → *Start Export*.

Os scripts guardam os 30 backups mais recentes da pasta e apagam os mais antigos. O arquivo tem seus dados financeiros: não mande para ninguém.

## 4. Restaurar um backup (ou levar os dados para o outro PC)

**Restaurar substitui o banco `dashboard` inteiro pelo do arquivo** — o que estava no banco e não estava no backup some. Se estiver em dúvida, faça um backup do banco atual antes.

- **Linux:** `sudo mysql < organizador-AAAA-MM-DD_HHMM.sql`
- **Windows (Workbench):** **Server > Data Import** → *Import from Self-Contained File* → escolha o `.sql` → *Start Import*.

Depois de restaurar, reinicie a API. Se o backup veio de um banco mais antigo, rode as migrações que faltarem (seção 2).
