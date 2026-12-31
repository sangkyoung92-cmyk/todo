#!/usr/bin/env bash
# 소유자가 Cloud Shell에서 실행한다. 열쇠 값은 화면에 출력하지 않는다.
set -euo pipefail
cd "$(dirname "$0")"
P=todo-b13b9; R=asia-northeast3; F=journalV3; S=journal-claude-key
URL="https://$R-$P.cloudfunctions.net/$F/mcp"
info(){ gcloud functions describe "$F" --gen2 --region="$R" --project="$P" --format="value($1)"; }

SA="$(info serviceConfig.serviceAccountEmail)"
[ -n "$SA" ] || { echo '기존 함수를 찾지 못했어요'; exit 1; }
BEFORE="$(info serviceConfig.environmentVariables.OWNER_UID)"
SERVICE="$(info serviceConfig.service)"; SERVICE="${SERVICE##*/}"
echo "되돌릴 때 쓸 이전 버전: $(gcloud run services describe "$SERVICE" --region="$R" --project="$P" --format='value(status.latestReadyRevisionName)')"

if ! gcloud secrets describe "$S" --project="$P" >/dev/null 2>&1; then
  gcloud secrets create "$S" --project="$P" --replication-policy=automatic --quiet
  NEW=1
fi
if [ "${NEW:-}" = 1 ] || [ "${1:-}" = --rotate ] || ! gcloud secrets versions access latest --secret="$S" --project="$P" >/dev/null 2>&1; then
  openssl rand -hex 32 | tr -d '\n' | gcloud secrets versions add "$S" --project="$P" --data-file=- --quiet
fi
gcloud secrets add-iam-policy-binding "$S" --project="$P" --member="serviceAccount:$SA" --role=roles/secretmanager.secretAccessor --quiet >/dev/null

V="$(gcloud secrets versions list "$S" --project="$P" --filter=state=ENABLED --sort-by=~createTime --limit=1 --format='value(name.basename())')"
# 지정하지 않은 환경 변수, 실행 계정, 다른 비밀값은 그대로 유지된다.
gcloud functions deploy "$F" --gen2 --region="$R" --project="$P" --source=. --update-secrets="CLAUDE_SECRET=$S:$V" --quiet >/dev/null
[ "$(info serviceConfig.environmentVariables.OWNER_UID)" = "$BEFORE" ] || { echo '설정이 달라졌어요. 확인이 필요해요'; exit 1; }

ask(){ curl -sS -m 60 -o "$OUT" -w '%{http_code}' -X POST "$URL" -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' "$@"; }
OUT="$(mktemp)"; HDR="$(mktemp)"; trap 'rm -f "$OUT" "$HDR"' EXIT
printf 'Authorization: Bearer %s' "$(gcloud secrets versions access "$V" --secret="$S" --project="$P")" > "$HDR"
BAD="$(ask -H 'Authorization: Bearer wrong' -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}')"
GOOD="$(ask -H "@$HDR" -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"journal_list","arguments":{"type":"project"}}}')"
if [ "$BAD" = 401 ] && [ "$GOOD" = 200 ] && ! grep -q '"isError":true' "$OUT" && grep -q 'total' "$OUT"; then
  echo "연결 준비 완료"
  echo "주소: $URL"
else
  echo "시험 실패: 잘못된 열쇠=$BAD, 올바른 열쇠=$GOOD"; exit 1
fi
