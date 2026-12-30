#!/bin/sh
set -eu
umask 077
cd "$(dirname "$0")/.."

: "${R2_ACCOUNT_ID:?Set R2_ACCOUNT_ID}"
: "${R2_BUCKET_NAME:?Set R2_BUCKET_NAME}"
: "${R2_ACCESS_KEY_ID:?Set R2_ACCESS_KEY_ID}"
: "${R2_SECRET_ACCESS_KEY:?Set R2_SECRET_ACCESS_KEY}"
export AWS_ACCESS_KEY_ID="$R2_ACCESS_KEY_ID"
export AWS_SECRET_ACCESS_KEY="$R2_SECRET_ACCESS_KEY"
export AWS_DEFAULT_REGION=auto
endpoint="https://$R2_ACCOUNT_ID.r2.cloudflarestorage.com"
prefix="${R2_BACKUP_PREFIX:-planner-backup}"
bucket="s3://$R2_BUCKET_NAME/$prefix"
pg_user="${POSTGRES_USER:-planner}"
pg_db="${POSTGRES_DB:-planner}"

workdir=$(mktemp -d)
restore_db=
cleanup() {
    if [ -n "$restore_db" ]; then
        docker compose exec -T postgres dropdb -U "$pg_user" --if-exists "$restore_db" || true
    fi
    rm -rf -- "$workdir"
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM

validate_key() {
    case "$1" in
        planner-????????T??????Z.dump.age) ;;
        *) printf '%s\n' 'Invalid backup filename' >&2; exit 1 ;;
    esac
}

case "${1:-backup}" in
    backup)
        : "${PLANNER_BACKUP_RECIPIENT:?Set the age recipient public key}"
        key="planner-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
        # Keep the dump in a private directory and upload only the encrypted archive.
        docker compose exec -T postgres pg_dump -U "$pg_user" -d "$pg_db" --format=custom > "$workdir/planner.dump"
        age -r "$PLANNER_BACKUP_RECIPIENT" -o "$workdir/$key" "$workdir/planner.dump"
        aws --endpoint-url "$endpoint" s3 cp "$workdir/$key" "$bucket/$key" --only-show-errors
        printf '%s\n' "$key"
        ;;
    list)
        aws --endpoint-url "$endpoint" s3 ls "$bucket/"
        ;;
    restore-check)
        : "${PLANNER_BACKUP_IDENTITY:?Set the path to the age private key}"
        key="${2:?Provide a backup object filename}"
        validate_key "$key"
        aws --endpoint-url "$endpoint" s3 cp "$bucket/$key" "$workdir/backup.age" --only-show-errors
        age -d -i "$PLANNER_BACKUP_IDENTITY" -o "$workdir/planner.dump" "$workdir/backup.age"
        candidate="planner_restore_$(date -u +%Y%m%d%H%M%S)_$$"
        docker compose exec -T postgres createdb -U "$pg_user" "$candidate"
        restore_db="$candidate"
        docker compose exec -T postgres pg_restore -U "$pg_user" -d "$restore_db" --no-owner --no-acl --exit-on-error < "$workdir/planner.dump"
        docker compose exec -T postgres psql -U "$pg_user" -d "$restore_db" -v ON_ERROR_STOP=1 \
            -c 'SELECT count(*) FROM spaces' -c 'SELECT count(*) FROM devices' -c 'SELECT count(*) FROM notes' \
            -c 'SELECT count(*) FROM calendar_todos' -c 'SELECT count(*) FROM calendar_subtasks'
        ;;
    restore)
        : "${PLANNER_BACKUP_IDENTITY:?Set the path to the age private key}"
        key="${2:?Provide a backup object filename}"
        confirm="${3:-}"
        validate_key "$key"
        if [ "$confirm" != "--confirm-overwrite" ]; then
            printf '%s\n' "This overwrites database '$pg_db'. Re-run with: $0 restore $key --confirm-overwrite" >&2
            exit 1
        fi
        aws --endpoint-url "$endpoint" s3 cp "$bucket/$key" "$workdir/backup.age" --only-show-errors
        age -d -i "$PLANNER_BACKUP_IDENTITY" -o "$workdir/planner.dump" "$workdir/backup.age"
        docker compose stop sync-server
        docker compose exec -T postgres pg_restore -U "$pg_user" -d "$pg_db" --clean --if-exists --no-owner --no-acl --exit-on-error < "$workdir/planner.dump"
        docker compose start sync-server
        ;;
    *) printf '%s\n' "Usage: $0 [backup|list|restore-check <backup-filename>|restore <backup-filename> --confirm-overwrite]" >&2; exit 1 ;;
esac
