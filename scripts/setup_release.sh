#!/usr/bin/env bash
# One-off release setup for Scorreggine. Run it in Google Cloud Shell, in the project that Segnapunti uses:
#   gh auth login && bash scripts/setup_release.sh
# It creates the upload key, three keyless service accounts (test, production, store listing) and the
# GitHub secrets and variables. It prints no password and can be run again: what exists is kept.
set -euo pipefail

REPO=mancio/Scorreggine
REPO_ID=1354646800
OWNER_ID=1766974
PROJECT_ID="${PROJECT_ID:-ecstatic-doodad-517810-t6}"
KEY_DIR="${KEY_DIR:-$HOME/scorreggine-upload-key}"

gh auth status >/dev/null || { echo "Run first: gh auth login"; exit 1; }
gcloud config set project "$PROJECT_ID" --quiet
PROJECT_NUMBER=$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')
gcloud services enable androidpublisher.googleapis.com iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com

# Upload key. Play App Signing keeps the real signing key; this one only signs uploads.
umask 077
mkdir -p "$KEY_DIR"
if [[ ! -f "$KEY_DIR/upload.p12" ]]; then
  openssl rand -hex 24 > "$KEY_DIR/password.txt"
  keytool -genkeypair -storetype PKCS12 -keystore "$KEY_DIR/upload.p12" -alias upload \
    -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=MancioTech, O=MancioTech, C=PL" \
    -storepass:file "$KEY_DIR/password.txt" -keypass:file "$KEY_DIR/password.txt"
fi
base64 -w 0 "$KEY_DIR/upload.p12" | gh secret set KEYSTORE_BASE64 -R "$REPO"
tr -d '\n' < "$KEY_DIR/password.txt" | gh secret set KEYSTORE_PASSWORD -R "$REPO"
printf upload | gh secret set KEY_ALIAS -R "$REPO"

identity() { # stage, condition, provider variable, account variable
  local pool="scorreggine-$1" sa="scorreggine-play-$1"
  local email="$sa@$PROJECT_ID.iam.gserviceaccount.com"
  gcloud iam service-accounts describe "$email" >/dev/null 2>&1 ||
    gcloud iam service-accounts create "$sa" --display-name="Scorreggine Play $1"
  gcloud iam workload-identity-pools describe "$pool" --location=global >/dev/null 2>&1 ||
    gcloud iam workload-identity-pools create "$pool" --location=global --display-name="Scorreggine $1"
  gcloud iam workload-identity-pools providers describe github --location=global \
    --workload-identity-pool="$pool" >/dev/null 2>&1 ||
    gcloud iam workload-identity-pools providers create-oidc github --location=global \
      --workload-identity-pool="$pool" --issuer-uri="https://token.actions.githubusercontent.com" \
      --attribute-mapping="google.subject=assertion.sub,attribute.repository_id=assertion.repository_id" \
      --attribute-condition="$2"
  # A new service account can take a few seconds to become visible to IAM.
  for attempt in 1 2 3 4 5 6; do
    gcloud iam service-accounts add-iam-policy-binding "$email" --role=roles/iam.workloadIdentityUser \
      --member="principalSet://iam.googleapis.com/projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$pool/attribute.repository_id/$REPO_ID" \
      >/dev/null && break
    [[ $attempt -lt 6 ]] || exit 1
    sleep 10
  done
  gh variable set "$3" -R "$REPO" -b "projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$pool/providers/github"
  gh variable set "$4" -R "$REPO" -b "$email"
  ACCOUNTS+=("$email")
}

ACCOUNTS=()
WORKFLOWS="mancio/Scorreggine/.github/workflows"
COMMON="assertion.repository_id == '$REPO_ID' && assertion.repository_owner_id == '$OWNER_ID'"
RELEASE="$COMMON && assertion.workflow_ref.startsWith('$WORKFLOWS/android-release.yml@refs/tags/')"
identity test "$RELEASE && assertion.ref.matches('^refs/tags/v[0-9]+[.][0-9]+[.][0-9]+-(alpha|beta|rc)[.][1-9][0-9]*\$')" \
  WIF_TEST_PROVIDER PLAY_TEST_SERVICE_ACCOUNT
identity production "$RELEASE && assertion.ref.matches('^refs/tags/v[0-9]+[.][0-9]+[.][0-9]+\$') && assertion.event_name == 'workflow_dispatch'" \
  WIF_PRODUCTION_PROVIDER PLAY_PRODUCTION_SERVICE_ACCOUNT
identity store "$COMMON && assertion.ref == 'refs/heads/main' && assertion.event_name == 'workflow_dispatch' && assertion.workflow_ref == '$WORKFLOWS/play-store-listing.yml@refs/heads/main'" \
  WIF_STORE_PROVIDER PLAY_STORE_SERVICE_ACCOUNT

# The first bundle of a new app is uploaded by hand; see docs/play-release.md.
gh variable list -R "$REPO" | grep -q '^PLAY_FIRST_RELEASE' || gh variable set PLAY_FIRST_RELEASE -R "$REPO" -b true

echo
echo "Done. Invite these accounts in Play Console (Users and permissions), only for Scorreggine:"
printf '  %s\n' "${ACCOUNTS[@]}"
echo "Back up the folder $KEY_DIR somewhere safe: Cloud Shell deletes unused home folders."
