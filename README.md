# Organizador

**Português** · [English](README.en.md)

Organizador financeiro pessoal feito para a realidade dos bancos brasileiros. Você sobe o extrato e a fatura em PDF, os comprovantes de Pix e boleto ou a foto de uma nota fiscal, e o Organizador transforma tudo em transações categorizadas, com orçamento do mês, gráficos e relatórios. Funciona como app instalado no celular, inclusive sem internet.

---

## Funcionalidades

### Importação automática
- **Extrato da conta e fatura do cartão em PDF.** O tipo do documento é reconhecido sozinho e cada linha vira uma transação com data, valor e descrição.
- **Extrato consolidado do Santander (conta corrente + poupança no mesmo PDF).** A soma das linhas é conferida com os saldos impressos pelo banco: se não bater, nada é importado. Dinheiro que só muda de lugar (conta ↔ poupança) fica fora dos totais.
- **Comprovantes de Pix e boleto em PDF.** Lê valor, data, quem recebeu e o identificador da transação.
- **Nota fiscal por foto.** A imagem é lida por IA (Google Gemini) e o CNPJ é consultado para identificar o estabelecimento. A nota entra como *pendente* e só conta nos totais depois que você confere.
- **Sem duplicar.** Arquivo repetido, linha já importada, fatura que também aparece como pagamento na conta, nota ou gasto manual que depois chega pelo extrato: tudo é reconhecido e ligado, sem contar duas vezes.
- **Dados sensíveis mascarados.** CPF, agência, conta e número de cartão são removidos da descrição antes de gravar.

### Organização
- **Categorização que aprende.** Ao categorizar uma transação, o Organizador cria uma regra pelas palavras da descrição e aplica nas próximas importações. Também oferece aplicar a mesma categoria nas transações parecidas.
- **Categorias com cor própria**, por usuário.
- **Reembolso ligado à compra:** os dois saem dos totais. Estorno no cartão desconta do gasto.
- **Lançamento manual** de gastos e ganhos, que se liga sozinho à linha do extrato quando ela chegar.

### Visão do dinheiro
- **Dashboard** com o mês atual, orçamento (alerta ao chegar perto e ao passar do limite), últimas transações e pendências.
- **Análises:** entradas × saídas mês a mês, maior gasto, média diária e gasto por categoria. Gráficos feitos em HTML/CSS, sem biblioteca.
- **Relatório anual ou mensal** exportado em **PDF** e **planilha (.xlsx)**, gerados no próprio servidor.
- **Filtros** por período, origem, categoria e status, e busca por nome ou valor.

### App no celular (PWA)
- **Instalável** pelo navegador, com ícone e tela cheia, sem loja de aplicativos.
- **Modo offline:** sem internet, o app mostra a última cópia dos dados, com transações, gráficos e totais funcionando. A cópia é atualizada toda vez que o app abre com internet.
- **Gasto lançado offline** entra na lista como "aguardando envio" e vai para o banco sozinho quando a conexão volta, sem duplicar mesmo que o envio se repita.
- **Português e inglês**, escolhido por usuário.

### Segurança
- Login com **cookie HttpOnly + SameSite=Strict** e token JWT de 24 h. Sair encerra a sessão em todos os aparelhos.
- **Verificação em duas etapas (TOTP)** opcional, compatível com Google Authenticator e similares, com QR code e 8 códigos de recuperação. O segredo fica **criptografado (AES-256-GCM)** no banco.
- **Esqueci a senha por e-mail:** link de uso único que vale 30 minutos, guardado só como hash, e limite de pedidos por e-mail e por dia. Toda troca de senha gera um e-mail de aviso.
- **Bloqueio de tentativas de login** por conta e por aparelho.
- Senhas com **BCrypt**, cabeçalhos de segurança (CSP, Referrer-Policy, Permissions-Policy) e arquivos enviados validados pelo conteúdo, com limites de tamanho e de páginas.
- O servidor não fica exposto na internet: o acesso é só por uma rede privada (Tailscale), e o backup diário é criptografado e guardado fora do servidor.

---

## Arquitetura

```
Navegador / app instalado (PWA)
  HTML + CSS + JavaScript puro · service worker · IndexedDB (cópia offline)
        │  HTTPS (Tailscale serve)
        ▼
API REST - Java 21 + Spring Boot 4
  resource (REST) → service (regras) → repository (Spring Data JPA)
  PDFBox (extratos, comprovantes e relatório em PDF) · Gemini (notas fiscais)
        │
        ▼
MySQL 8.4
```

- **Front sem build e sem framework:** cada página carrega seus scripts em ordem. Os totais e gráficos são calculados no aparelho, e é isso que permite o modo offline completo.
- **Back-end em camadas**, com as regras de negócio concentradas nos *services*: leitura de cada tipo de documento, categorização, deduplicação e relatórios.
- **Banco versionado por migrações SQL** numeradas, além de um `schema.sql` que cria o banco do zero.

## Tecnologias

| Camada | Tecnologias |
|---|---|
| Front-end | HTML5, CSS3, JavaScript (ES2022), Service Worker, IndexedDB, Web App Manifest |
| Back-end | Java 21, Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Mail), java-jwt, Apache PDFBox 3, ZXing |
| Banco | MySQL 8.4 |
| IA | Google Gemini (leitura de nota fiscal) |
| Infra | Linux, systemd, Tailscale, nftables, backup criptografado com age |

## Estrutura do projeto

```
front/                  páginas, estilos, scripts, ícones, manifest e service worker
back-end/finance-api/   API Spring Boot (Maven)
  db/schema.sql         cria o banco do zero
  db/migracoes/         mudanças de banco numeradas
documentacao/
  GUIA-DO-PROGRAMADOR.txt   referência técnica detalhada
```

## Rodando localmente

Requisitos: **JDK 21** e **MySQL 8.4**.

1. Crie o banco com `back-end/finance-api/db/schema.sql` e um usuário próprio para a aplicação (passo a passo em `db/LEIA-ME-BANCO.md`).
2. Copie `back-end/finance-api/.env.exemplo` para `.env` e preencha.
3. Suba a API com `back-end/finance-api/iniciar-api-linux.sh` (ou `iniciar-api-windows.bat`). Ela fica em `127.0.0.1:8080`.
4. Abra a pasta `front/` com um servidor estático na porta 5500 (por exemplo, o Live Server do VS Code).

Os detalhes técnicos (endpoints, regras de domínio, configuração e segurança) estão em [documentacao/GUIA-DO-PROGRAMADOR.txt](documentacao/GUIA-DO-PROGRAMADOR.txt).

---

## Licença

© 2026 Felipe de Souza Casale. **Todos os direitos reservados.** Você pode ler o código e rodar localmente para estudo e avaliação pessoal, sem fins comerciais. Qualquer outro uso (comercial, copiar para outro projeto, redistribuir) exige autorização por escrito: abra uma issue. Veja [LICENSE](LICENSE).
