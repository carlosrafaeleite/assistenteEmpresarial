#!/usr/bin/env bash
# ==============================================================================
# Restauração / Teste de Backup do PostgreSQL + pgvector (aifast)
# Uso: DB_PASSWORD=xxx ./scripts/restore-postgres.sh /var/backups/aifast/arquivo.sql.gz
# ==============================================================================
set -euo pipefail

BACKUP_FILE="${1:?Informe o caminho do arquivo .sql.gz para restaurar}"
DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-5435}"
DB_NAME="${DB_NAME:-assistenteEmpresarial}"
DB_USERNAME="${DB_USERNAME:-postgres}"

if [[ ! -f "${BACKUP_FILE}" ]]; then
  echo "Erro: arquivo não encontrado: ${BACKUP_FILE}" >&2
  exit 1
fi

echo "[$(date -Iseconds)] Verificando integridade de ${BACKUP_FILE}..."
gzip -t "${BACKUP_FILE}"

echo "[$(date -Iseconds)] Restaurando em ${DB_NAME}@${DB_HOST}:${DB_PORT}..."
gunzip -c "${BACKUP_FILE}" | PGPASSWORD="${DB_PASSWORD:?Defina DB_PASSWORD}" \
  psql -v ON_ERROR_STOP=1 -h "${DB_HOST}" -p "${DB_PORT}" -U "${DB_USERNAME}" -d "${DB_NAME}"

echo "[$(date -Iseconds)] Restauração concluída com sucesso."
