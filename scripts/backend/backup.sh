#!/usr/bin/env bash
# Согласованная резервная копия SANBAI: SQLite online backup + каталог files.
# Требования: bash, python3 (sqlite3 из stdlib), coreutils.
# Запуск: SANBAI_DATA_DIR=/var/lib/sanbai BACKUP_DIR=/var/backups/sanbai scripts/backend/backup.sh
set -euo pipefail

DATA_DIR="${SANBAI_DATA_DIR:-./sanbai-data}"
BACKUP_ROOT="${BACKUP_DIR:-./backups}"
DB_FILE="$DATA_DIR/sanbai.db"
FILES_DIR="$DATA_DIR/files"

if [ ! -f "$DB_FILE" ]; then
    echo "Database not found: $DB_FILE" >&2
    exit 1
fi
if ! command -v python3 >/dev/null 2>&1; then
    echo "python3 is required" >&2
    exit 1
fi

mkdir -p "$BACKUP_ROOT"
TIMESTAMP="$(date +%Y%m%d-%H%M%S)"
DESTINATION="$BACKUP_ROOT/sanbai-$TIMESTAMP"
if [ -e "$DESTINATION" ]; then
    echo "Backup destination already exists: $DESTINATION" >&2
    exit 1
fi
mkdir -p "$DESTINATION"

cleanup_on_failure() {
    local status=$?
    if [ "$status" -ne 0 ] && [ "${KEEP_BACKUP_ON_FAILURE:-0}" != "1" ]; then
        echo "Backup failed, removing incomplete $DESTINATION" >&2
        rm -rf "$DESTINATION"
    fi
}
trap cleanup_on_failure EXIT

# Сначала снимок БД: сервер пишет файл на диск до коммита транзакции,
# поэтому последующее копирование files гарантированно захватит все файлы из снимка.
python3 - "$DB_FILE" "$DESTINATION/sanbai.db" <<'PY'
import sqlite3
import sys

source_path, destination_path = sys.argv[1], sys.argv[2]
source = sqlite3.connect(source_path, timeout=10)
destination = sqlite3.connect(destination_path)
try:
    with destination:
        source.backup(destination)
finally:
    destination.close()
    source.close()
PY

if [ -d "$FILES_DIR" ]; then
    cp -a "$FILES_DIR" "$DESTINATION/files"
else
    mkdir -p "$DESTINATION/files"
fi

cat > "$DESTINATION/manifest.txt" <<EOF
created_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)
source_data_dir=$DATA_DIR
EOF

if command -v sha256sum >/dev/null 2>&1; then
    (cd "$DESTINATION" && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)
fi

trap - EXIT
echo "$DESTINATION"
