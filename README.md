# Organizador

Português · [English](README.en.md)

[![Testes](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/testes.yml/badge.svg)](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/testes.yml) [![Dependências](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/dependencias.yml/badge.svg)](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/dependencias.yml)

Organizador financeiro pessoal pensado para os extratos de bancos brasileiros. Recebe o extrato e a fatura do cartão em PDF, comprovantes de Pix e boleto e fotos de nota fiscal, e transforma tudo em transações categorizadas, com orçamento mensal, gráficos e relatórios. Roda no navegador ou instalado no celular, e continua funcionando sem internet.

![Dashboard](docs/imagens/dashboard.png)

## O que ele faz

### Importação

O extrato da conta e a fatura do cartão são lidos direto do PDF. O tipo do documento é detectado pelo conteúdo: uma fatura enviada no lugar do extrato (ou o contrário) é recusada com aviso, em vez de virar transação errada.

Para o extrato consolidado do Santander (conta corrente e poupança no mesmo arquivo) existe um leitor próprio: a soma das linhas é conferida com os saldos que o banco imprime e, se não fechar, nada é importado. Transferências entre conta e poupança ficam fora dos totais, já que o dinheiro só mudou de lugar.

Também entram:
- comprovantes de Pix e boleto em PDF (valor, data, destinatário e identificador da transação);
- fotos de nota fiscal, lidas pelo Google Gemini, com consulta do CNPJ para identificar o estabelecimento. A nota fica pendente até ser conferida e só então conta nos totais.

Nada é contado duas vezes: arquivo repetido, linha já importada, pagamento de fatura que aparece no extrato da conta, nota fiscal ou lançamento manual que depois chega pelo extrato, tudo isso é reconhecido e ligado à transação certa. Antes de gravar, CPF, agência, conta e número de cartão são removidos das descrições.

### Categorias e regras

Quando uma transação é categorizada, o sistema guarda uma regra baseada nas palavras da descrição e a aplica nas próximas importações, além de sugerir a mesma categoria para transações parecidas que já estão no banco. Cada usuário tem as próprias categorias, com cor.

Reembolsos podem ser ligados à compra original, e aí os dois saem dos totais. Estorno no cartão abate do gasto em vez de virar entrada. Gastos lançados à mão se ligam sozinhos à linha do extrato quando ela chega.

### Dashboard, análises e relatórios

- Dashboard com o mês atual, orçamento (avisa aos 80% e ao estourar), últimas transações e notas pendentes.
- Análises de entradas e saídas por mês, maior gasto, média diária e gasto por categoria. Os gráficos são HTML e CSS, sem biblioteca.
- Relatório anual ou de um mês em PDF e em planilha .xlsx, gerados no servidor.
- Filtros por período, origem, categoria e status, e busca por descrição ou valor.

### Celular e modo offline

É um PWA: dá para instalar pelo navegador e usar como app, sem loja. Toda vez que o app abre com internet, ele guarda uma cópia dos dados no aparelho. Sem conexão, as telas usam essa cópia, e transações, gráficos e totais continuam funcionando; só exportar, importar e editar ficam bloqueados.

Um gasto lançado offline aparece na lista como "aguardando envio" e é gravado no banco quando a conexão volta. Cada lançamento leva um identificador único, então reenviar não duplica.

A interface tem português e inglês, escolhido por usuário.

### Segurança

- Sessão em cookie HttpOnly e SameSite=Strict, com JWT de 24 horas. Sair encerra a sessão em todos os aparelhos.
- Verificação em duas etapas (TOTP) opcional, compatível com Google Authenticator e similares, com 8 códigos de recuperação. O segredo é guardado cifrado com AES-256-GCM.
- Recuperação de senha por e-mail com link de uso único válido por 30 minutos, guardado só como hash e com limite de pedidos. Toda troca de senha dispara um e-mail de aviso.
- Bloqueio de tentativas de login por conta e por aparelho.
- Senhas com BCrypt, cabeçalhos CSP, Referrer-Policy e Permissions-Policy, e arquivos validados pelo conteúdo, com limite de tamanho e de páginas.
- Em produção a API não fica exposta na internet: o acesso é só pela rede privada do Tailscale, e o backup diário sai da máquina criptografado.

## Telas

![Navegando pelo app](docs/imagens/navegacao.gif)

| Transações | Análises |
|---|---|
| ![Transações](docs/imagens/transacoes.png) | ![Análises](docs/imagens/analises.png) |

![Relatório anual](docs/imagens/relatorios.png)

No celular, instalado como app. À direita, o modo offline usando a cópia guardada no aparelho:

![Celular e modo offline](docs/imagens/celular.png)

Sem internet: o gasto lançado fica "aguardando envio" e vai para o banco sozinho quando a conexão volta.

<img src="docs/imagens/offline.gif" alt="Gasto lançado offline e enviado quando a conexão volta" width="360">

Todos os dados das imagens são fictícios.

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

O front não tem build nem framework; cada página carrega seus scripts em ordem. Como totais e gráficos são calculados no próprio aparelho, o modo offline funciona sem nenhuma versão reduzida das telas.

No back-end, as regras ficam nos services: leitura de cada tipo de documento, categorização, deduplicação e relatórios. O banco evolui por migrações SQL numeradas, e o `schema.sql` cria a versão atual do zero.

## Tecnologias

| Camada | Tecnologias |
|---|---|
| Front-end | HTML5, CSS3, JavaScript (ES2022), Service Worker, IndexedDB, Web App Manifest |
| Back-end | Java 21, Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Mail), java-jwt, Apache PDFBox 3, ZXing |
| Banco | MySQL 8.4 |
| IA | Google Gemini (leitura de nota fiscal) |
| Infra | Linux, systemd, Tailscale, nftables, backup criptografado com age |

## Estrutura

```
front/                  páginas, estilos, scripts, ícones, manifest e service worker
back-end/finance-api/   API Spring Boot (Maven)
  db/schema.sql         cria o banco do zero
  db/migracoes/         migrações numeradas
  src/test/             testes do back-end e de segurança, PDFs fictícios
front/testes/           testes do front-end
.github/workflows/      testes e verificação de dependências no GitHub Actions
documentacao/
  GUIA-DO-PROGRAMADOR.txt   referência técnica
```

## Testes

A cada push, o GitHub Actions roda quatro conjuntos de testes:

- **Back-end (175 testes, JUnit):** leitura de extrato, fatura e comprovantes a partir de PDFs fictícios gerados para os testes, deduplicação, categorização, regras de totais, reembolso, TOTP conferido com os vetores da RFC 6238 e a cifra do segredo.
- **Segurança (30 testes):** sobem a API contra um MySQL descartável e atacam por HTTP. Entre outros: um usuário tentando ler ou apagar dados de outro, token inventado ou assinado com outra chave, cookie sem o cabeçalho anti-CSRF, força bruta no login, IP falsificado no X-Forwarded-For, arquivo disfarçado de PDF, HTML na descrição e reenvio do mesmo gasto offline.
- **Front-end (77 testes, node:test):** regras de totais, formatação de valores, modo offline com um IndexedDB simulado e a lista de arquivos guardados pelo service worker.
- **Migrações:** um banco antigo com todas as migrações aplicadas precisa ficar idêntico ao criado pelo `schema.sql`, sem perder dados.

As regras de totais existem nos dois lados, no relatório do back-end e nas telas, e um arquivo de casos fictícios em comum garante que os dois chegam aos mesmos números. Toda semana, e a cada push, o Trivy procura falhas conhecidas (CVE) nas bibliotecas do `.jar`. Nenhum teste chama serviço externo: Gemini, consulta de CNPJ e e-mail são simulados.

Para rodar na sua máquina (os três últimos usam Docker):

```
cd back-end/finance-api && ./mvnw test   # back-end
./testar-seguranca.sh                    # segurança
./testar-migracoes.sh                    # migrações
../../front/testar-front.sh              # front-end
```

## Rodando localmente

Precisa de JDK 21 e MySQL 8.4.

1. Crie o banco com `back-end/finance-api/db/schema.sql` e um usuário próprio para a aplicação (passo a passo em `db/LEIA-ME-BANCO.md`).
2. Copie `back-end/finance-api/.env.exemplo` para `.env` e preencha.
3. Suba a API com `back-end/finance-api/iniciar-api-linux.sh` (ou `iniciar-api-windows.bat`); ela escuta em `127.0.0.1:8080`.
4. Sirva a pasta `front/` na porta 5500 (o Live Server do VS Code resolve).
5. Opcional: `bash scripts/carregar-teste.sh tudo` envia os extratos e comprovantes fictícios dos testes para a sua conta, para ver as telas com dados.

Endpoints, regras de domínio, configuração e detalhes de segurança estão no [guia do programador](documentacao/GUIA-DO-PROGRAMADOR.txt).

## Licença

© 2026 Felipe de Souza Casale. Todos os direitos reservados. O código pode ser lido e executado localmente para estudo e avaliação pessoal, sem fins comerciais. Qualquer outro uso, como uso comercial, aproveitar partes em outro projeto ou redistribuir, depende de autorização por escrito; para pedir, abra uma issue. Texto completo em [LICENSE](LICENSE).
