#!/usr/bin/env bash
# Submits the TMS WhatsApp template pack to Meta for approval (V86, ADR-032 addendum).
#
#   WABA_ID=...  WHATSAPP_CLOUD_TOKEN=...  PUBLIC_BASE_URL=https://tms.example.com \
#     ./submit-templates.sh [es es_PE]
#
# One POST /{waba-id}/message_templates per file and language. The token is read from the environment and
# never printed. PUBLIC_BASE_URL must be the frontend's public origin - the same value as the backend's
# TMS_PUBLIC_BASE_URL - because Meta stores the button URL with the template and appends only the token.
set -euo pipefail

: "${WABA_ID:?set WABA_ID (WhatsApp Business Account id)}"
: "${WHATSAPP_CLOUD_TOKEN:?set WHATSAPP_CLOUD_TOKEN (system user token with whatsapp_business_management)}"
: "${PUBLIC_BASE_URL:?set PUBLIC_BASE_URL, e.g. https://tms.example.com}"
GRAPH_API="${WHATSAPP_CLOUD_API_URL:-https://graph.facebook.com/v21.0}"
BASE="${PUBLIC_BASE_URL%/}"

if [ "$#" -gt 0 ]; then
  LANGUAGES=("$@")
else
  LANGUAGES=(es)
fi

HERE="$(cd "$(dirname "$0")" && pwd)"
for file in "$HERE"/tms_*.json; do
  for language in "${LANGUAGES[@]}"; do
    payload="$(sed -e "s#__PUBLIC_BASE_URL__#${BASE}#g" \
                   -e "s#\"language\": \"es\"#\"language\": \"${language}\"#" "$file")"
    name="$(basename "$file" .json)"
    printf '%s (%s): ' "$name" "$language"
    curl -sS -X POST "${GRAPH_API}/${WABA_ID}/message_templates" \
      -H "Authorization: Bearer ${WHATSAPP_CLOUD_TOKEN}" \
      -H "Content-Type: application/json" \
      --data-binary "$payload"
    printf '\n'
  done
done
