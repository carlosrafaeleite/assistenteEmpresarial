#!/usr/bin/env bash
# ==============================================================================
# Backup Automatizado do PostgreSQL + pgvector (aifast)
# Uso em cron diário (ex: 03:00):
#   0 3 * * * /opt/aifast/scripts/backup-postgres.sh >> /var/log/aifast-backup.log 2>&1
# ==============================================================================
set -euo pipefail

DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-5435}"
DB_NAME="${DB_NAME:-assistenteEmpresarial}"
DB_USERNAME="${DB_USERNAME:-postgres}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/aifast}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
S3_BACKUP_BUCKET="${S3_BACKUP_BUCKET:-}"
S3_ENDPOINT="${S3_ENDPOINT:-}"

TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
BACKUP_FILE="${BACKUP_DIR}/${DB_NAME}_${TIMESTAMP}.sql.gz"

mkdir -p "${BACKUP_DIR}"

echo "[$(date -Iseconds)] Iniciando backup de ${DB_NAME}@${DB_HOST}:${DB_PORT}..."

PGPASSWORD="${DB_PASSWORD:?Defina DB_PASSWORD antes de executar o backup}" \
  pg_dump -h "${DB_HOST}" -p "${DB_PORT}" -U "${DB_USERNAME}" \
    --format=plain --no-owner --no-privileges "${DB_NAME}" \
  | gzip -9 > "${BACKUP_FILE}"

# Verifica integridade do arquivo gzip gerado
gzip -t "${BACKUP_FILE}"
SIZE_HUMAN="$(du -h "${BACKUP_FILE}" | cut -f1)"
echo "[$(date -Iseconds)] Backup local criado e verificado: ${BACKUP_FILE} (${SIZE_HUMAN})"

# Envio opcional para Object Storage (AWS S3 / Cloudflare R2 / MinIO)
if [[ -n "${S3_BACKUP_BUCKET}" ]]; then
  if command -v aws >/dev/null 2>&1; then
    EXTRA_ARGS=()
    if [[ -n "${S3_ENDPOINT}" ]]; then
      EXTRA_ARGS+=(--endpoint-url "${S3_ENDPOINT}")
    fi
    aws s3 cp "${BACKUP_FILE}" "s3://${S3_BACKUP_BUCKET}/postgres/$(basename "${BACKUP_FILE}")" "${EXTRA_ARGS[@]}"
    echo "[$(date -Iseconds)] Backup enviado para s3://${S3_BACKUP_BUCKET}/postgres/$(basename "${BACKUP_FILE}")"
  else
    echo "[$(date -Iseconds)] AVISO: aws CLI não encontrado; pulando envio para S3."
  fi
fi

# Retenção local
find "${BACKUP_DIR}" -type f -name "${DB_NAME}_*.sql.gz" -mtime +"${RETENTION_DAYS}" -delete
echo "[$(date -Iseconds)] Rotação concluída (retenção: ${RETENTION_DAYS} dias)."
