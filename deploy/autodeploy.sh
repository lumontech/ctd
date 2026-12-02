#!/usr/bin/env bash
# Controlla se su GitHub c'è una versione nuova del branch e, se sì, la installa.
# Eseguito ogni 2 minuti dal timer systemd "ctd-autodeploy" (vedi setup-autodeploy.sh).
set -euo pipefail
REPO_DIR="$(cd "$(dirname "$0")/.." && pwd)"
LOG=/var/log/ctd-deploy.log
exec 9>/run/ctd-autodeploy.lock
flock -n 9 || exit 0   # un aggiornamento è già in corso

cd "$REPO_DIR"
BRANCH="$(git rev-parse --abbrev-ref HEAD)"
git fetch -q origin "$BRANCH"
LOCAL="$(git rev-parse HEAD)"
REMOTE="$(git rev-parse "origin/$BRANCH")"
[ "$LOCAL" = "$REMOTE" ] && exit 0

{
  echo "=== $(date '+%F %T') aggiornamento ${LOCAL:0:7} -> ${REMOTE:0:7}"
  git log --oneline "$LOCAL..$REMOTE" | head -20
  # .env non è versionato: reset --hard non lo tocca
  git reset -q --hard "origin/$BRANCH"
  if bash deploy/install.sh; then
    echo "=== $(date '+%F %T') OK"
  else
    echo "=== $(date '+%F %T') ERRORE: installazione fallita (i container precedenti restano attivi se la build non è andata a buon fine)"
  fi
} >> "$LOG" 2>&1
