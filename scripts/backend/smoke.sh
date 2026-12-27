#!/usr/bin/env bash
# Проверка живого SANBAI-сервера по HTTP: регистрация, привязка, push/pull и файл.
# Требования: bash, curl, python3. Запуск: SANBAI_URL=http://127.0.0.1:8080 scripts/backend/smoke.sh
set -euo pipefail

BASE_URL="${SANBAI_URL:-http://127.0.0.1:8080}"
BASE_URL="${BASE_URL%/}"

if ! command -v curl >/dev/null 2>&1; then
    echo "curl is required" >&2
    exit 1
fi
if ! command -v python3 >/dev/null 2>&1; then
    echo "python3 is required" >&2
    exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

json_get() {
    python3 -c '
import json
import sys

with open(sys.argv[1], "r", encoding="utf-8") as handle:
    data = json.load(handle)
value = data
for key in sys.argv[2:]:
    value = value[key]
if isinstance(value, bool):
    print(str(value).lower())
else:
    print(value)
' "$1" "${@:2}"
}

check_status() {
    local expected="$1"
    local actual="$2"
    local label="$3"
    if [ "$actual" != "$expected" ]; then
        echo "FAIL: $label: expected HTTP $expected, got $actual" >&2
        exit 1
    fi
}

echo "Checking $BASE_URL"

STATUS="$(curl -sS -o "$TMP_DIR/health.json" -w '%{http_code}' "$BASE_URL/health")"
check_status "200" "$STATUS" "health"
HEALTH="$(json_get "$TMP_DIR/health.json" status)"
if [ "$HEALTH" != "ok" ]; then
    echo "FAIL: unexpected health response: $HEALTH" >&2
    exit 1
fi

SUFFIX="$(date +%s)-$RANDOM"
ATHLETE_USERNAME="smoke_athlete_$SUFFIX"
TRAINER_USERNAME="smoke_trainer_$SUFFIX"
PASSWORD="smoke-password-123"

cat > "$TMP_DIR/register_athlete.json" <<JSON
{"username":"$ATHLETE_USERNAME","password":"$PASSWORD"}
JSON
STATUS="$(curl -sS -o "$TMP_DIR/athlete_auth.json" -w '%{http_code}' \
    -H 'Content-Type: application/json' \
    --data-binary @"$TMP_DIR/register_athlete.json" \
    "$BASE_URL/api/v1/auth/register")"
check_status "201" "$STATUS" "register athlete"

cat > "$TMP_DIR/register_trainer.json" <<JSON
{"username":"$TRAINER_USERNAME","password":"$PASSWORD"}
JSON
STATUS="$(curl -sS -o "$TMP_DIR/trainer_auth.json" -w '%{http_code}' \
    -H 'Content-Type: application/json' \
    --data-binary @"$TMP_DIR/register_trainer.json" \
    "$BASE_URL/api/v1/auth/register")"
check_status "201" "$STATUS" "register trainer"

ATHLETE_TOKEN="$(json_get "$TMP_DIR/athlete_auth.json" token)"
ATHLETE_ID="$(json_get "$TMP_DIR/athlete_auth.json" me userId)"
TRAINER_TOKEN="$(json_get "$TMP_DIR/trainer_auth.json" token)"
TRAINER_INVITE="$(json_get "$TMP_DIR/trainer_auth.json" me inviteCode)"

STATUS="$(curl -sS -o "$TMP_DIR/me.json" -w '%{http_code}' \
    -H "Authorization: Bearer $ATHLETE_TOKEN" \
    "$BASE_URL/api/v1/me")"
check_status "200" "$STATUS" "me"

cat > "$TMP_DIR/link.json" <<JSON
{"inviteCode":"$TRAINER_INVITE"}
JSON
STATUS="$(curl -sS -o "$TMP_DIR/link_response.json" -w '%{http_code}' \
    -H 'Content-Type: application/json' \
    -H "Authorization: Bearer $ATHLETE_TOKEN" \
    --data-binary @"$TMP_DIR/link.json" \
    "$BASE_URL/api/v1/links")"
check_status "200" "$STATUS" "link"
LINKED="$(json_get "$TMP_DIR/link_response.json" alreadyLinked)"
if [ "$LINKED" != "false" ]; then
    echo "FAIL: expected alreadyLinked=false, got $LINKED" >&2
    exit 1
fi

LOCAL_ATHLETE_ID="$(python3 -c 'import uuid; print(uuid.uuid4())')"
TRAINING_ID="$(python3 -c 'import uuid; print(uuid.uuid4())')"
FILE_BYTES="smoke-fit-bytes"

python3 - "$TMP_DIR/push.json" "$LOCAL_ATHLETE_ID" "$TRAINING_ID" "$FILE_BYTES" <<'PY'
import base64
import json
import sys

output_path, athlete_id, training_id, file_text = sys.argv[1:5]
payload = {
    "athletes": [
        {
            "id": athlete_id,
            "name": "Smoke Athlete",
            "dateOfBirthMillis": 946684800000,
            "isMale": True,
            "speedCoachSerial": "SMOKE-1",
        }
    ],
    "weights": [
        {
            "athleteId": athlete_id,
            "dateMillis": 1700000000000,
            "weightTenths": 755,
        }
    ],
    "trainings": [
        {
            "id": training_id,
            "dateMillis": 1700000100000,
            "type": "SINGLE",
            "pieces": [
                {
                    "athleteId": athlete_id,
                    "order": 0,
                    "distanceMeters": 2000,
                    "timeMillis": 420000,
                    "strokeRate": 32.0,
                }
            ],
            "sourceFileExtension": "fit",
            "sourceFileBase64": base64.b64encode(file_text.encode("utf-8")).decode("ascii"),
        }
    ],
}
with open(output_path, "w", encoding="utf-8") as handle:
    json.dump(payload, handle)
PY

STATUS="$(curl -sS -o "$TMP_DIR/push_response.json" -w '%{http_code}' \
    -H 'Content-Type: application/json' \
    -H "Authorization: Bearer $ATHLETE_TOKEN" \
    --data-binary @"$TMP_DIR/push.json" \
    "$BASE_URL/api/v1/sync/push")"
check_status "200" "$STATUS" "push"

PULL_URL="$BASE_URL/api/v1/sync/pull?since=0"
STATUS="$(curl -sS -o "$TMP_DIR/pull.json" -w '%{http_code}' \
    -H "Authorization: Bearer $TRAINER_TOKEN" \
    "$PULL_URL")"
check_status "200" "$STATUS" "trainer pull"

python3 - "$TMP_DIR/pull.json" "$LOCAL_ATHLETE_ID" "$TRAINING_ID" "$ATHLETE_ID" <<'PY'
import json
import sys

path, athlete_id, training_id, owner_id = sys.argv[1:5]
with open(path, "r", encoding="utf-8") as handle:
    data = json.load(handle)

assert data["revision"] > 0, "revision must be positive"
athletes = {item["id"]: item for item in data["athletes"]}
assert athlete_id in athletes, "athlete not returned by pull"
assert athletes[athlete_id]["ownerAccountId"] == owner_id, "ownerAccountId mismatch"
weights = [item for item in data["weights"] if item["athleteId"] == athlete_id]
assert len(weights) == 1 and weights[0]["weightTenths"] == 755, "weight mismatch"
trainings = {item["id"]: item for item in data["trainings"]}
assert training_id in trainings, "training not returned by pull"
training = trainings[training_id]
assert training["sourceFileExtension"] == "fit", "extension mismatch"
assert "sourceFileBase64" not in training, "pull must not include file bytes"
assert len(training["pieces"]) == 1, "pieces mismatch"
print("pull ok, revision", data["revision"])
PY

STATUS="$(curl -sS -o "$TMP_DIR/file.bin" -w '%{http_code}' \
    -H "Authorization: Bearer $TRAINER_TOKEN" \
    "$BASE_URL/api/v1/files/$TRAINING_ID")"
check_status "200" "$STATUS" "download file"
if [ "$(cat "$TMP_DIR/file.bin")" != "$FILE_BYTES" ]; then
    echo "FAIL: file content mismatch" >&2
    exit 1
fi

STATUS="$(curl -sS -o "$TMP_DIR/logout.json" -w '%{http_code}' \
    -X POST \
    -H "Authorization: Bearer $ATHLETE_TOKEN" \
    "$BASE_URL/api/v1/auth/logout")"
check_status "204" "$STATUS" "logout"

STATUS="$(curl -sS -o "$TMP_DIR/after_logout.json" -w '%{http_code}' \
    -H "Authorization: Bearer $ATHLETE_TOKEN" \
    "$BASE_URL/api/v1/me")"
check_status "401" "$STATUS" "old token rejected after logout"

echo "Smoke test passed: $BASE_URL"
