# CTD — piattaforma gestionale multitenant

Un solo programma: monolite **Java 21 / Spring Boot 3.5.6 / Spring AI 1.0.3** su **PostgreSQL 17 + pgvector** (schema `amm`),
frontend **Angular 20** compilato e servito da **nginx**.

| Cartella | Contenuto |
|---|---|
| `backend/` | API REST, sicurezza, job schedulati, migrazioni Flyway (`src/main/resources/db/migration`) |
| `frontend/` | Angular 20 (26 aree nel menu a sinistra, registro in `src/app/core/areas.ts`) + `nginx.conf` |
| `deploy/` | `docker-compose.yml` (progetto isolato `ctd`), `install.sh` per la VPS, `.env.example` |

## Processi

- **Multitenant tra utenti.** Ogni azienda è un tenant; un utente può appartenere a più tenant con ruolo
  `OWNER > ADMIN > MEMBER > VIEWER` e passare dall'uno all'altro dalla barra in alto. L'isolamento è applicato da Hibernate
  (`@TenantId`): ogni query è filtrata sul tenant del token JWT.
- **Calendario condiviso con email.** Eventi condivisi o privati, partecipanti interni/esterni, inviti `.ics` via email
  con link Accetto/Forse/Rifiuto senza login, promemoria, export iCalendar.
- **Spedizioni in griglia (stile foglio di calcolo).** Colonne fisse più colonne personalizzate (testo, numero, data, selezione,
  checkbox…), modifica per cella, layout condiviso, storico stati, notifica al destinatario, export CSV.
  Le righe si compilano a mano o in automatico dalle API.
- **Canali.** Dove si inseriscono le API:
  - *API in ingresso (PUSH)*: un sistema esterno chiama `POST /api/v1/shipments` con una chiave del canale; il JSON
    viene convertito con la mappatura campi (JSON Pointer).
  - *API da interrogare (PULL)*: URL, autenticazione (Bearer, header, Basic), mappatura e frequenza; import automatico ogni N minuti.
  - *Provider email*: **Aruba** (`imaps.aruba.it:993` / `smtps.aruba.it:465`), **Aruba Business** (`in.postassl.it:993` /
    `out.postassl.it:465`), **Aruba PEC** (`imaps.pec.aruba.it` / `smtps.pec.aruba.it`), modificabili.
- **Posta personale.** Al primo accesso ogni utente collega la propria casella (scegliendo il provider) e da **Posta** può
  leggere (IMAP) e inviare (SMTP, con copia in "Inviata"). Le password sono cifrate AES-GCM.
- **Pannello API.** Chiavi con scope (`shipments:read/write`, `calendar:read/write`), scadenza, revoca, limite richieste
  al minuto, statistiche di utilizzo, documentazione OpenAPI su `/swagger-ui.html`.
- **Conoscenza.** Base di conoscenza aziendale a note collegate (`[[Titolo]]`), vista a grafo, assistente vocale
  con sfera animata. Parte con le note su CTD Centro Tessile Denim raccolte da fonti pubbliche (da verificare).
  Con il profilo `ai` usa Spring AI (embedding su pgvector + modello chat); senza, risponde con ricerca testuale.

## Avvio in locale

```bash
# database (PostgreSQL con pgvector)
docker run -d --name ctd-db -e POSTGRES_DB=ctd -e POSTGRES_USER=ctd -e POSTGRES_PASSWORD=ctd -p 5432:5432 pgvector/pgvector:pg17
# backend su :8080
cd backend && mvn spring-boot:run
# frontend su :4200 (proxy verso :8080)
cd frontend && npm ci && npx ng serve
```

Primo accesso: `admin@ctd.local` / `CambiaSubito!2026` (configurabile con `ADMIN_EMAIL` / `ADMIN_PASSWORD`).

## Pubblicazione sulla VPS

Sulla VPS, da root, nella cartella del repository:

```bash
bash deploy/install.sh
```

Lo script non tocca gli altri progetti: crea il progetto docker `ctd` (rete `ctd_net`, volume `ctd_pgdata`), espone il web
solo su `127.0.0.1:8095` e aggiunge **un solo file** di configurazione per `ctd.81.17.100.112.nip.io` al reverse proxy
esistente (nginx dell'host). Genera `deploy/.env` con segreti casuali e stampa la password iniziale dell'amministratore.
HTTPS: con certbot installato impostare `CERTBOT_EMAIL=...` prima di lanciare lo script.

Aggiornamento: `git pull && bash deploy/install.sh`.

## Variabili principali

Vedi `deploy/.env.example`. Per l'AI: `SPRING_PROFILES_ACTIVE=ai`, `OPENAI_API_KEY`, opzionali `AI_CHAT_MODEL`,
`AI_EMBEDDING_MODEL`, `AI_EMBEDDING_DIMENSIONS` (deve coincidere con la dimensione della tabella `amm.vector_store`).

### Aggiornamento automatico sulla VPS
Una volta sola, sul server: `bash /opt/ctd/deploy/setup-autodeploy.sh`.
Da quel momento ogni 2 minuti il server controlla il branch su GitHub e, se ci sono novità, reinstalla (`deploy/install.sh`).
Registro: `tail -f /var/log/ctd-deploy.log` · Disattivare: `systemctl disable --now ctd-autodeploy.timer`.
