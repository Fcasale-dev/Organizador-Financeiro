# Organizador

[Português](README.md) · **English**

A personal finance organizer built for how Brazilian banks actually work. Upload your bank statement and credit card bill as PDF, your Pix and boleto receipts, or a photo of a receipt (nota fiscal), and Organizador turns everything into categorized transactions with a monthly budget, charts and reports. It runs as an installed app on your phone, even offline.

---

## Features

### Automatic import
- **Bank statement and credit card bill (PDF).** The document type is detected automatically and every line becomes a transaction with date, amount and description.
- **Santander consolidated statement (checking + savings in one PDF).** The parsed lines are checked against the balances printed by the bank: if they don't add up, nothing is imported. Money that only moves between your own accounts (checking ↔ savings) is left out of the totals.
- **Pix and boleto receipts (PDF):** reads amount, date, recipient and transaction ID.
- **Receipt by photo.** The image is read by AI (Google Gemini) and the company's CNPJ is looked up to identify the store. It comes in as *pending* and only counts after you review it.
- **No duplicates.** A repeated file, an already imported line, a card bill that also shows up as a payment in the checking account, a receipt or manual entry that later arrives in the statement: all of them are recognized and linked, never counted twice.
- **Sensitive data masked.** National ID (CPF), branch, account and card numbers are stripped from descriptions before saving.

### Organization
- **Categorization that learns.** When you categorize a transaction, Organizador creates a rule from the description's words and applies it to future imports. It also offers to apply the same category to similar transactions.
- **Color-coded categories**, per user.
- **Refunds linked to the purchase:** both leave the totals. Card chargebacks reduce the expense.
- **Manual entries** for expenses and income, linked automatically to the statement line when it arrives.

### Seeing your money
- **Dashboard** with the current month, budget (warning when getting close to and when over the limit), latest transactions and pending items.
- **Analytics:** income × expenses month by month, largest expense, daily average and spending per category. Charts are built with plain HTML/CSS, no charting library.
- **Yearly or monthly report** exported as **PDF** and **spreadsheet (.xlsx)**, generated on the server.
- **Filters** by period, source, category and status, plus search by name or amount.

### Mobile app (PWA)
- **Installable** from the browser, with its own icon and full screen, no app store needed.
- **Offline mode:** without internet the app shows the latest copy of your data, with transactions, charts and totals fully working. The copy is refreshed every time the app opens online.
- **Expenses added offline** show up as "waiting to sync" and are sent automatically when the connection returns, never duplicated even if the upload is retried.
- **Portuguese and English**, chosen per user.

### Security
- Login with an **HttpOnly + SameSite=Strict cookie** and a 24 h JWT. Logging out ends the session on every device.
- Optional **two-factor authentication (TOTP)**, compatible with Google Authenticator and similar apps, with QR code and 8 recovery codes. The secret is **encrypted (AES-256-GCM)** in the database.
- **Password reset by e-mail:** single-use link valid for 30 minutes, stored only as a hash, with per-address and daily request limits. Every password change sends a notification e-mail.
- **Login attempt lockout** per account and per device.
- **BCrypt** passwords, security headers (CSP, Referrer-Policy, Permissions-Policy), and uploads validated by their content, with size and page limits.
- The server is not exposed to the internet: access only through a private network (Tailscale), with an encrypted daily backup stored off the server.

---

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

- **Front-end with no build step and no framework:** each page loads its scripts in order. Totals and charts are computed on the device, which is what makes the full offline mode possible.
- **Layered back-end**, with business rules concentrated in the *services*: parsing each document type, categorization, de-duplication and reports.
- **Database versioned by numbered SQL migrations**, plus a `schema.sql` that creates it from scratch.

## Tech stack

| Layer | Technologies |
|---|---|
| Front-end | HTML5, CSS3, JavaScript (ES2022), Service Worker, IndexedDB, Web App Manifest |
| Back-end | Java 21, Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Mail), java-jwt, Apache PDFBox 3, ZXing |
| Database | MySQL 8.4 |
| AI | Google Gemini (receipt reading) |
| Infra | Linux, systemd, Tailscale, nftables, encrypted backup with age |

## Project structure

```
front/                  pages, styles, scripts, icons, manifest and service worker
back-end/finance-api/   Spring Boot API (Maven)
  db/schema.sql         creates the database from scratch
  db/migracoes/         numbered database migrations
documentacao/
  GUIA-DO-PROGRAMADOR.txt   detailed technical reference (Portuguese)
```

The code, identifiers and technical docs are in Portuguese.

## Running locally

Requirements: **JDK 21** and **MySQL 8.4**.

1. Create the database with `back-end/finance-api/db/schema.sql` and a dedicated database user for the app (steps in `db/LEIA-ME-BANCO.md`).
2. Copy `back-end/finance-api/.env.exemplo` to `.env` and fill it in.
3. Start the API with `back-end/finance-api/iniciar-api-linux.sh` (or `iniciar-api-windows.bat`). It listens on `127.0.0.1:8080`.
4. Serve the `front/` folder with a static server on port 5500 (for example VS Code's Live Server).

---

## License

© 2026 Felipe de Souza Casale. **All rights reserved.** You may read the code and run it locally for personal study and evaluation, non-commercially. Any other use (commercial, copying into another project, redistribution) requires written permission: open an issue. See [LICENSE](LICENSE).
