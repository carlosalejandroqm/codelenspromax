#!/usr/bin/env bash
# Despliega CodeLens en el servidor desde tu maquina.
#   ./deploy/deploy.sh usuario@IP
#
# Copia el codigo con rsync (no hace falta dar acceso a GitHub al servidor),
# construye las imagenes alla y levanta los contenedores. Los datos (H2,
# workspaces, certificados) viven en volumenes de Docker y sobreviven a cada
# despliegue.
set -euo pipefail

TARGET=${1:?Uso: ./deploy/deploy.sh usuario@IP}
APP_DIR=/opt/codelens
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
COMPOSE="docker compose -f docker-compose.yml -f docker-compose.prod.yml"

echo "==> Copiando el codigo a $TARGET:$APP_DIR"
rsync -az --delete \
  --exclude '.git/' --exclude '.env' --exclude '**/target/' --exclude '**/node_modules/' \
  --exclude 'frontend/dist/' --exclude 'frontend/.angular/' --exclude 'data/' --exclude '**/data/' \
  --exclude 'logs/' --exclude 'docs/' --exclude '.DS_Store' --exclude '.claude/' \
  "$ROOT/" "$TARGET:$APP_DIR/"

# Primer despliegue: crea .env con un JWT_SECRET aleatorio y se detiene para que completes el resto.
if ! ssh "$TARGET" "test -f $APP_DIR/.env"; then
  echo "==> No hay .env en el servidor; creando uno a partir de .env.example"
  ssh "$TARGET" "cd $APP_DIR && cp .env.example .env && chmod 600 .env && \
    sed -i \"s|^JWT_SECRET=.*|JWT_SECRET=\$(openssl rand -base64 48 | tr -d '\\n/+=')|\" .env"
  cat <<EOF

Falta completar el .env del servidor (el JWT_SECRET ya se genero):
  ssh $TARGET nano $APP_DIR/.env
    DOMAIN=...              tu dominio, o la IP con sslip.io (p. ej. 203-0-113-10.sslip.io)
    ANTHROPIC_API_KEY=...   opcional; sin ella CodeLens funciona solo con reglas
Luego vuelve a correr: ./deploy/deploy.sh $TARGET
EOF
  exit 0
fi

echo "==> Construyendo imagenes y levantando contenedores (la primera vez tarda varios minutos)"
# COMPOSE_PARALLEL_LIMIT evita compilar los 5 servicios Java a la vez y quedarse sin memoria.
ssh "$TARGET" "cd $APP_DIR && COMPOSE_PARALLEL_LIMIT=2 $COMPOSE build && $COMPOSE up -d --remove-orphans && $COMPOSE ps"

DOMAIN=$(ssh "$TARGET" "grep -E '^DOMAIN=' $APP_DIR/.env | cut -d= -f2-")
echo
echo "Listo: https://$DOMAIN"
echo "Logs:  ssh $TARGET 'cd $APP_DIR && $COMPOSE logs -f --tail=100'"
