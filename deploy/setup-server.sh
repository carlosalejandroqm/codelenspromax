#!/usr/bin/env bash
# Prepara un servidor Ubuntu 22.04/24.04 recien creado para correr CodeLens.
# Se ejecuta UNA vez, en el servidor, con sudo:
#   ssh usuario@IP 'sudo bash -s' < deploy/setup-server.sh
set -euo pipefail

APP_DIR=/opt/codelens
APP_USER=${SUDO_USER:-$(whoami)}

echo "==> Actualizando paquetes"
apt-get update -y
DEBIAN_FRONTEND=noninteractive apt-get upgrade -y
apt-get install -y ca-certificates curl rsync ufw

if ! command -v docker >/dev/null 2>&1; then
  echo "==> Instalando Docker (script oficial)"
  curl -fsSL https://get.docker.com | sh
fi
usermod -aG docker "$APP_USER"
systemctl enable --now docker

# Cinco JVM + build de Maven no caben holgadas en 4 GB sin swap.
if ! swapon --show | grep -q '/swapfile'; then
  echo "==> Creando 4 GB de swap"
  fallocate -l 4G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

echo "==> Firewall: solo SSH, HTTP y HTTPS"
ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw allow 443/udp
ufw --force enable

mkdir -p "$APP_DIR"
chown "$APP_USER":"$APP_USER" "$APP_DIR"

echo
echo "Servidor listo. Cierra la sesion SSH y vuelve a entrar para que '$APP_USER' pueda usar docker."
