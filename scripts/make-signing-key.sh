#!/usr/bin/env bash
# One-time: make the key that signs Calm ports release builds, and (optionally) store it as GitHub secrets.
#
#   scripts/make-signing-key.sh            # make the key, print what to do
#   scripts/make-signing-key.sh --set      # also set the four GitHub secrets with the gh CLI
#
# KEEP A COPY of calm-ports-signing/ somewhere private (a password manager). Lose the key and
# installed copies can no longer be updated: you would uninstall and reinstall. Never commit it;
# the folder is git-ignored. Needs keytool (any JDK) and openssl.
set -euo pipefail

DIR="${SIGNING_DIR:-calm-ports-signing}"
REPO="${REPO:-rohan123089/calm-ports}"
KS="$DIR/calm-release.jks"
if [ -e "$KS" ]; then
  echo "$KS already exists. Move it away first; refusing to overwrite a signing key." >&2
  exit 1
fi
mkdir -p "$DIR"
chmod 700 "$DIR"

PASS="$(openssl rand -base64 24 | tr -d '/+=' | cut -c1-24)"
ALIAS="calm-ports"
keytool -genkeypair -keystore "$KS" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 36500 \
  -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=Calm ports, O=Personal" >/dev/null

umask 077
if base64 -w0 "$KS" >/dev/null 2>&1; then
  base64 -w0 "$KS" > "$DIR/keystore.b64"
else
  base64 "$KS" | tr -d '\n' > "$DIR/keystore.b64"
fi
printf 'CALM_KEYSTORE_PASSWORD=%s\nCALM_KEY_PASSWORD=%s\nCALM_KEY_ALIAS=%s\n' "$PASS" "$PASS" "$ALIAS" > "$DIR/secrets.txt"

if [ "${1:-}" = "--set" ]; then
  command -v gh >/dev/null || { echo "gh CLI not found" >&2; exit 1; }
  gh secret set CALM_KEYSTORE_B64 -R "$REPO" < "$DIR/keystore.b64"
  printf '%s' "$PASS" | gh secret set CALM_KEYSTORE_PASSWORD -R "$REPO"
  printf '%s' "$PASS" | gh secret set CALM_KEY_PASSWORD -R "$REPO"
  printf '%s' "$ALIAS" | gh secret set CALM_KEY_ALIAS -R "$REPO"
  echo "Secrets set on $REPO. The next push builds a signed release APK."
else
  echo "Key made in $DIR/. Add four secrets to $REPO (Settings > Secrets and variables > Actions):"
  echo "  CALM_KEYSTORE_B64       contents of $DIR/keystore.b64"
  echo "  CALM_KEYSTORE_PASSWORD  from $DIR/secrets.txt"
  echo "  CALM_KEY_PASSWORD       from $DIR/secrets.txt"
  echo "  CALM_KEY_ALIAS          calm-ports"
  echo "Or re-run with --set to do it with the gh CLI (move $DIR away first)."
fi
echo "Back up $DIR somewhere private. Do not commit it."
