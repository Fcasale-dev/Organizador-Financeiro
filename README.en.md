# Organizador

[Português](README.md) · English

[![Tests](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/testes.yml/badge.svg)](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/testes.yml) [![Dependencies](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/dependencias.yml/badge.svg)](https://github.com/Fcasale-dev/Organizador-Financeiro/actions/workflows/dependencias.yml)

A personal finance organizer built around Brazilian bank statements. It takes checking account statements and credit card bills as PDF, Pix and boleto receipts, and photos of store receipts (notas fiscais), and turns them into categorized transactions with a monthly budget, charts and reports. It runs in the browser or installed on a phone, and keeps working offline.

![Dashboard](docs/imagens/dashboard.png)

## What it does

### Importing

Account statements and card bills are parsed straight from the PDF. The document type is detected from its content: a card bill uploaded where a statement was expected (or the other way around) is rejected with a warning instead of becoming wrong transactions.

Santander's consolidated statement (checking and savings in one file) has its own parser: the sum of the lines is checked against the balances printed by the bank, and if it doesn't match, nothing is imported. Transfers between checking and savings stay out of the totals, since the money only moved.

It also accepts:
- Pix and boleto receipts as PDF (amount, date, recipient and transaction ID);
- receipt photos, read by Google Gemini, with a CNPJ lookup to identify the store. A receipt stays pending until reviewed and only then counts toward the totals.

Nothing is counted twice. Repeated files, lines already imported, card payments that also show up in the checking statement, receipts or manual entries that later arrive through the statement: all of these are recognized and linked to the right transaction. Before saving, CPF, branch, account and card numbers are stripped from descriptions.

### Categories and rules

When a transaction gets a category, the system stores a rule based on the words in its description and applies it to future imports, and it also offers the same category for similar transactions already in the database. Each user has their own color-coded categories.

Refunds can be linked to the original purchase, which takes both out of the totals. A card chargeback reduces the expense instead of counting as income. Manual entries link themselves to the statement line once it arrives.

### Dashboard, analytics and reports

- Dashboard with the current month, budget (warns at 80% and when exceeded), latest transactions and pending receipts.
- Analytics for income and expenses per month, largest expense, daily average and spending by category. Charts are plain HTML and CSS, no charting library.
- Yearly or single-month report as PDF and as an .xlsx spreadsheet, generated on the server.
- Filters by period, source, category and status, plus search by description or amount.

### Mobile and offline

It's a PWA, so it can be installed from the browser and used as an app, no store involved. Every time the app opens online, it saves a copy of the data on the device. Without a connection the screens use that copy, and transactions, charts and totals keep working; only exporting, importing and editing are blocked.

An expense added offline shows up as "waiting to sync" and is saved to the database when the connection comes back. Each entry carries a unique ID, so a retry never creates a duplicate.

The interface is available in Portuguese and English, chosen per user.

### Security

- Session in an HttpOnly, SameSite=Strict cookie with a 24-hour JWT. Logging out ends the session on every device.
- Optional two-factor authentication (TOTP), compatible with Google Authenticator and similar apps, with 8 recovery codes. The secret is stored encrypted with AES-256-GCM.
- Password reset by e-mail with a single-use link valid for 30 minutes, stored only as a hash and rate limited. Every password change sends a notification e-mail.
- Login attempt lockout per account and per device.
- BCrypt passwords, CSP, Referrer-Policy and Permissions-Policy headers, and uploads validated by content with size and page limits.
- In production the API is not exposed to the internet: access only through a private Tailscale network, and the daily backup leaves the machine encrypted.

## Screenshots

![Using the app](docs/imagens/navegacao.gif)

| Transactions | Analytics |
|---|---|
| ![Transactions](docs/imagens/transacoes.png) | ![Analytics](docs/imagens/analises.png) |

![Yearly report](docs/imagens/relatorios.png)

On a phone, installed as an app. On the right, offline mode using the copy stored on the device:

![Phone and offline mode](docs/imagens/celular.png)

Offline: an expense added without a connection shows up as "waiting to sync" and is saved to the database once the connection returns.

<img src="docs/imagens/offline.gif" alt="Expense added offline and synced when the connection returns" width="360">

The screenshots use fictitious data and the Portuguese interface.

## Architecture

```
Browser / installed app (PWA)
  Plain HTML + CSS + JavaScript · service worker · IndexedDB (offline copy)
        │  HTTPS (Tailscale serve)
        ▼
REST API - Java 21 + Spring Boot 4
  resource (REST) → service (business rules) → repository (Spring Data JPA)
  PDFBox (statements, receipts and PDF report) · Gemini (receipt photos)
        │
        ▼
MySQL 8.4
```

The front-end has no build step and no framework; each page loads its scripts in order. Since totals and charts are computed on the device, offline mode works without a stripped-down version of the screens.

On the back-end, the business rules live in the services: parsing each document type, categorization, de-duplication and reports. The database evolves through numbered SQL migrations, and `schema.sql` creates the current version from scratch.

## Tech stack

| Layer | Technologies |
|---|---|
| Front-end | HTML5, CSS3, JavaScript (ES2022), Service Worker, IndexedDB, Web App Manifest |
| Back-end | Java 21, Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Mail), java-jwt, Apache PDFBox 3, ZXing |
| Database | MySQL 8.4 |
| AI | Google Gemini (receipt reading) |
| Infra | Linux, systemd, Tailscale, nftables, encrypted backup with age |

## Structure

```
front/                  pages, styles, scripts, icons, manifest and service worker
back-end/finance-api/   Spring Boot API (Maven)
  db/schema.sql         creates the database from scratch
  db/migracoes/         numbered migrations
  src/test/             back-end and security tests, fictitious PDFs
front/testes/           front-end tests
.github/workflows/      tests and dependency scanning on GitHub Actions
documentacao/
  GUIA-DO-PROGRAMADOR.txt   technical reference (Portuguese)
```

Code, identifiers and technical docs are in Portuguese.

## Tests

Every push runs four test suites on GitHub Actions:

- **Back-end (175 tests, JUnit):** parsing statements, card bills and receipts from fictitious PDFs generated for the tests, de-duplication, categorization, totals rules, refunds, TOTP checked against the RFC 6238 test vectors, and secret encryption.
- **Security (30 tests):** start the API against a throwaway MySQL and attack it over HTTP. Among others: a user trying to read or delete another user's data, forged tokens or tokens signed with another key, cookies without the anti-CSRF header, login brute force, a spoofed X-Forwarded-For IP, a file disguised as a PDF, HTML in descriptions and the same offline expense sent twice.
- **Front-end (77 tests, node:test):** totals rules, amount formatting, offline mode with a simulated IndexedDB, and the list of files cached by the service worker.
- **Migrations:** an old database with every migration applied must end up identical to one created by `schema.sql`, with no data loss.

The totals rules exist on both sides, in the back-end report and in the screens, and a shared file of fictitious cases makes sure both reach the same numbers. Every week, and on every push, Trivy scans the `.jar` libraries for known vulnerabilities (CVE). No test calls an external service: Gemini, the CNPJ lookup and e-mail are mocked.

To run them locally (the last three need Docker):

```
cd back-end/finance-api && ./mvnw test   # back-end
./testar-seguranca.sh                    # security
./testar-migracoes.sh                    # migrations
../../front/testar-front.sh              # front-end
```

## Running locally

You need JDK 21 and MySQL 8.4.

1. Create the database with `back-end/finance-api/db/schema.sql` and a dedicated database user for the app (steps in `db/LEIA-ME-BANCO.md`).
2. Copy `back-end/finance-api/.env.exemplo` to `.env` and fill it in.
3. Start the API with `back-end/finance-api/iniciar-api-linux.sh` (or `iniciar-api-windows.bat`); it listens on `127.0.0.1:8080`.
4. Serve the `front/` folder on port 5500 (VS Code's Live Server works).
5. Optional: `bash scripts/carregar-teste.sh tudo` uploads the fictitious statements and receipts used by the tests to your account, so the screens have data.

Endpoints, domain rules, configuration and security details are in the [developer guide](documentacao/GUIA-DO-PROGRAMADOR.txt) (Portuguese).

## License

© 2026 Felipe de Souza Casale. All rights reserved. The code may be read and run locally for personal study and evaluation, non-commercially. Any other use, such as commercial use, reusing parts in another project or redistribution, requires written permission; to ask, open an issue. Full text in [LICENSE](LICENSE).
