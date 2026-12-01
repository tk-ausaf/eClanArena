#!/usr/bin/env sh
# Creates ./secrets with random values for the JWT key and MinIO password, and empty placeholders for the
# optional ones. Existing files are left alone. Values are written without a trailing newline.
set -eu
cd "$(dirname "$0")/.."
mkdir -p secrets
chmod 700 secrets

rand() { head -c 48 /dev/urandom | base64 | tr -d '\n/+=' | cut -c1-48; }

make_secret() {
  if [ ! -f "secrets/$1" ]; then
    printf '%s' "$2" > "secrets/$1"
    chmod 600 "secrets/$1"
    echo "created secrets/$1"
  fi
}

make_secret jwt_secret "$(rand)"
make_secret jwt_previous_secrets ""
make_secret minio_password "$(rand)"
make_secret google_client_secret ""
make_secret smtp_password ""
make_secret super_admin_password ""
echo "Done. Put real values in google_client_secret, smtp_password and super_admin_password if you use them."
