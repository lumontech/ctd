#!/usr/bin/env bash
# Attiva (una volta sola) l'aggiornamento automatico di CTD: ogni 2 minuti il server
# controlla GitHub e, se ci sono novità, reinstalla. Non tocca altri progetti.
# Disattivare:  systemctl disable --now ctd-autodeploy.timer
set -euo pipefail
REPO_DIR="$(cd "$(dirname "$0")/.." && pwd)"

cat > /etc/systemd/system/ctd-autodeploy.service <<UNIT
[Unit]
Description=CTD - aggiornamento automatico da GitHub
After=network-online.target docker.service
Wants=network-online.target

[Service]
Type=oneshot
ExecStart=/usr/bin/env bash ${REPO_DIR}/deploy/autodeploy.sh
Nice=10
UNIT

cat > /etc/systemd/system/ctd-autodeploy.timer <<UNIT
[Unit]
Description=CTD - controlla aggiornamenti ogni 2 minuti

[Timer]
OnBootSec=2min
OnUnitActiveSec=2min
Persistent=true

[Install]
WantedBy=timers.target
UNIT

systemctl daemon-reload
systemctl enable --now ctd-autodeploy.timer
touch /var/log/ctd-deploy.log
echo "Aggiornamento automatico attivo."
echo "Stato:   systemctl list-timers ctd-autodeploy.timer"
echo "Registro: tail -f /var/log/ctd-deploy.log"
