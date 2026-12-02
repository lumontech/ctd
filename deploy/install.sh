#!/usr/bin/env bash
# Installa/aggiorna CTD sulla VPS senza toccare gli altri progetti:
#  - tutto vive in un progetto docker compose "ctd" (rete ctd_net, volume ctd_pgdata)
#  - il web ascolta solo su 127.0.0.1:8095; il dominio nip.io viene agganciato al reverse proxy esistente
# Uso (da root, nella cartella del repository):  bash deploy/install.sh
set -euo pipefail

cd "$(dirname "$0")"
DEPLOY_DIR="$(pwd)"
IP="${VPS_IP:-81.17.100.112}"
DOMAIN_DEFAULT="ctd.${IP}.nip.io"

say() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[1;33m!! %s\033[0m\n' "$*"; }
# niente pipe verso head: con pipefail il SIGPIPE di tr farebbe uscire lo script
rand() { local s; s="$(head -c 4096 /dev/urandom | LC_ALL=C tr -dc 'A-Za-z0-9')"; printf '%s' "${s:0:$1}"; }

command -v docker >/dev/null || { echo "Docker non installato: installalo prima (https://docs.docker.com/engine/install/)"; exit 1; }
docker compose version >/dev/null || { echo "Serve il plugin 'docker compose'"; exit 1; }

# ---------- configurazione ----------
if [ -f .env ] && ! grep -qE "^ADMIN_PASSWORD=.+" .env; then rm -f .env; fi
if [ ! -f .env ]; then
  say "Creo .env con segreti casuali"
  ADMIN_PW="$(rand 16)"
  cat > .env <<ENV
DOMAIN=${DOMAIN_DEFAULT}
PUBLIC_URL=http://${DOMAIN_DEFAULT}
CTD_HTTP_BIND=127.0.0.1:8095
DB_PASSWORD=$(rand 32)
JWT_SECRET=$(rand 64)
ENCRYPTION_KEY=$(rand 48)
ADMIN_EMAIL=admin@ctd.local
ADMIN_PASSWORD=${ADMIN_PW}
MAIL_ENABLED=false
MAIL_FROM=CTD <noreply@ctd.local>
ENV
  chmod 600 .env
  echo "Credenziali iniziali: admin@ctd.local / ${ADMIN_PW}  (salvate in ${DEPLOY_DIR}/.env, cambiale al primo accesso)"
fi
# .env non viene eseguito come script bash (valori come "CTD <noreply@...>" lo romperebbero): leggo solo cio' che serve
envget() { grep -E "^$1=" .env | tail -n1 | cut -d= -f2- || true; }
DOMAIN="$(envget DOMAIN)"; DOMAIN="${DOMAIN:-$DOMAIN_DEFAULT}"
CTD_HTTP_BIND="$(envget CTD_HTTP_BIND)"; CTD_HTTP_BIND="${CTD_HTTP_BIND:-127.0.0.1:8095}"
CERTBOT_EMAIL="${CERTBOT_EMAIL:-$(envget CERTBOT_EMAIL)}"
PORT="${CTD_HTTP_BIND##*:}"

# ---------- porta libera? ----------
if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE "[:.]${PORT}\$" && ! docker ps --format '{{.Names}}' | grep -q '^ctd-web'; then
  warn "La porta ${PORT} è già usata da un altro servizio: imposta CTD_HTTP_BIND=127.0.0.1:<porta libera> in deploy/.env e rilancia."
  exit 1
fi

# ---------- build e avvio ----------
say "Build e avvio container (progetto docker 'ctd')"
docker compose -p ctd up -d --build

say "Attendo che l'applicazione sia pronta"
for i in $(seq 1 60); do
  if curl -fsS "http://127.0.0.1:${PORT}/actuator/health/readiness" >/dev/null 2>&1; then echo "OK"; break; fi
  sleep 3
  [ "$i" = 60 ] && { warn "L'app non risponde: docker compose -p ctd logs app"; exit 1; }
done

# ---------- reverse proxy per il dominio ----------
say "Collego il dominio ${DOMAIN}"
PROXY_SNIPPET="server {
    listen 80;
    server_name ${DOMAIN};
    client_max_body_size 25m;
    location / {
        proxy_pass http://127.0.0.1:${PORT};
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_read_timeout 120s;
    }
}"

if systemctl is-active --quiet nginx 2>/dev/null; then
  # nginx sull'host: aggiungo SOLO un nuovo file per questo dominio
  if [ -d /etc/nginx/sites-available ]; then
    CONF=/etc/nginx/sites-available/ctd-nip.conf
    echo "$PROXY_SNIPPET" > "$CONF"
    ln -sf "$CONF" /etc/nginx/sites-enabled/ctd-nip.conf
  else
    CONF=/etc/nginx/conf.d/ctd-nip.conf
    echo "$PROXY_SNIPPET" > "$CONF"
  fi
  if nginx -t; then
    systemctl reload nginx
    echo "Configurato nginx dell'host: $CONF"
  else
    rm -f "$CONF" /etc/nginx/sites-enabled/ctd-nip.conf
    warn "nginx -t fallito: ho rimosso il file aggiunto, nessuna modifica applicata"; exit 1
  fi
  if command -v certbot >/dev/null && [ -n "${CERTBOT_EMAIL:-}" ]; then
    certbot --nginx -d "$DOMAIN" --non-interactive --agree-tos -m "$CERTBOT_EMAIL" --redirect \
      && sed -i "s|^PUBLIC_URL=.*|PUBLIC_URL=https://${DOMAIN}|" .env \
      && docker compose -p ctd up -d app || warn "Certificato HTTPS non ottenuto (limiti Let's Encrypt su nip.io?): resto in HTTP"
  fi
elif docker ps --format '{{.Image}}' | grep -qi traefik; then
  warn "Trovato Traefik in Docker: aggiungi al servizio 'web' le label del router per Host(\`${DOMAIN}\`) e collega la rete di Traefik."
elif systemctl is-active --quiet caddy 2>/dev/null; then
  # Caddy sull'host: file separato + una sola riga "import" nel Caddyfile (con backup e rollback)
  CADDYFILE="${CADDYFILE:-/etc/caddy/Caddyfile}"
  SNIP=/etc/caddy/ctd-nip.caddy
  cat > "$SNIP" <<CADDY
${DOMAIN} {
	encode gzip
	request_body {
		max_size 25MB
	}
	reverse_proxy 127.0.0.1:${PORT}
}
CADDY
  BACKUP="${CADDYFILE}.bak-ctd-$(date +%Y%m%d%H%M%S)"
  cp -a "$CADDYFILE" "$BACKUP"
  grep -qF "import ${SNIP}" "$CADDYFILE" || printf '\n# CTD (aggiunto da /opt/ctd/deploy/install.sh)\nimport %s\n' "$SNIP" >> "$CADDYFILE"
  if caddy validate --config "$CADDYFILE" --adapter caddyfile >/dev/null 2>&1 && systemctl reload caddy; then
    echo "Configurato Caddy dell'host: $SNIP (backup: $BACKUP)"
    sed -i "s|^PUBLIC_URL=.*|PUBLIC_URL=https://${DOMAIN}|" .env
    docker compose -p ctd up -d app
    echo "HTTPS: il certificato può richiedere qualche secondo"
  else
    cp -a "$BACKUP" "$CADDYFILE"; rm -f "$SNIP"
    systemctl reload caddy || true
    warn "Validazione Caddy fallita: ripristinato il Caddyfile originale, nessuna modifica. Dettagli: caddy validate --config $CADDYFILE"
    exit 1
  fi
elif ! ss -ltn | awk '{print $4}' | grep -qE '[:.]80$'; then
  warn "Nessun reverse proxy e porta 80 libera: espongo CTD direttamente sulla 80"
  sed -i 's|^CTD_HTTP_BIND=.*|CTD_HTTP_BIND=0.0.0.0:80|' .env
  docker compose -p ctd up -d web
else
  warn "Porta 80 occupata da un servizio non riconosciuto: configura a mano il proxy verso 127.0.0.1:${PORT}"
  echo "$PROXY_SNIPPET"
fi

say "Indirizzo: $(envget PUBLIC_URL)"
docker compose -p ctd ps
