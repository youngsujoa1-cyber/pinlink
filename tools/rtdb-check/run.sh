#!/usr/bin/env bash
# PinLink Realtime Database 왕복 검사 (v1.1.0) — 앱과 **같은 모양의 요청**을 그대로 보낸다.
#
# 검사하는 것
#   1) 데이터베이스가 열려 있고 공개 규칙으로 읽기/쓰기가 되는가 (앱은 키 없이 REST 로 붙는다)
#   2) 방 문서 만들기·읽기·약속 장소 PATCH(지우기는 null)
#   3) 멤버 9키(coords·속도·체류·at) 저장·읽기
#   4) 채팅 저장·조회(orderBy="$key"&limitToFirst) — 최신 글이 먼저 오는지
#   5) 무전 음성(base64) 저장·조회·삭제
#   6) 나가기(멤버 삭제)·방 정리
#
# 키/주소는 local.properties 또는 환경변수에서 읽는다 (저장소에는 값이 없다).
# 사용: bash tools/rtdb-check/run.sh
set -uo pipefail
cd "$(dirname "$0")/../.."

PROPS=${PROPS:-local.properties}
PROJECT_ID=${FIREBASE_PROJECT_ID:-$(grep -E '^FIREBASE_PROJECT_ID=' "$PROPS" 2>/dev/null | tail -1 | cut -d= -f2- | tr -d '[:space:]')}
PROJECT_ID=${PROJECT_ID:-pinlink-live}
BASE=${RTDB_URL:-$(grep -E '^RTDB_URL=' "$PROPS" 2>/dev/null | tail -1 | cut -d= -f2- | tr -d '[:space:]')}
BASE=${BASE:-https://$PROJECT_ID-default-rtdb.asia-southeast1.firebasedatabase.app}

CODE=${CODE:-CHKRT1}
DEVICE=${DEVICE:-rtdbcheck-0001}
TMP=$(mktemp -d)
PASS=0
FAIL=0
trap 'rm -rf "$TMP"' EXIT

say() { printf '%s\n' "$*"; }
ok() { PASS=$((PASS + 1)); say "PASS  $1"; }
no() { FAIL=$((FAIL + 1)); say "FAIL  $1"; }

# req method path [bodyfile] -> 마지막 줄에 HTTP 코드
req() {
  local method=$1 path=$2 body=${3:-}
  local out="$TMP/body.json"
  if [ -n "$body" ]; then
    curl -s -m 15 -o "$out" -w '%{http_code}' -X "$method" \
      -H 'Content-Type: application/json; charset=utf-8' --data @"$body" "$path"
  else
    curl -s -m 15 -o "$out" -w '%{http_code}' -X "$method" "$path"
  fi
}

expect_code() {
  if [ "$2" = "$3" ]; then ok "$1 → $3"; else no "$1 → $3 (기대 $2)"; sed 's/^/        /' "$TMP/body.json" | head -3; fi
}

expect_body() { # 이름 기대문자열
  if grep -q -- "$2" "$TMP/body.json"; then ok "$1"; else no "$1 (본문에 '$2' 없음)"; sed 's/^/        /' "$TMP/body.json" | head -3; fi
}

now=$(( $(date +%s) * 1000 ))

say "· 데이터베이스: $BASE (project $PROJECT_ID)"
say ""

# ─────────────────────────────────────────── 1) 규칙 — 방 코드 아래만 열려 있고 뿌리는 닫혀 있다
# (뿌리가 열려 있으면 누구나 모든 방을 훑을 수 있다. 규칙은 rooms/$code 만 허용한다)
expect_code "뿌리는 닫혀 있다(전체 훑기 차단)" 401 "$(req GET "$BASE/.json?shallow=true")"
expect_body "뿌리 거부 사유" "Permission denied"

# ─────────────────────────────────────────── 2) 방 만들기·읽기·약속
cat > "$TMP/room.json" <<JSON
{"owner":"서버검사","createdAt":$now,"hostDeviceId":"$DEVICE"}
JSON
expect_code "방 만들기(PATCH)" 200 "$(req PATCH "$BASE/rooms/$CODE.json" "$TMP/room.json")"
expect_code "방 읽기" 200 "$(req GET "$BASE/rooms/$CODE.json")"
expect_body "방 문서에 소유자·시각" '"owner":"서버검사"'
expect_body "방 문서에 만든 시각" "\"createdAt\":$now"

cat > "$TMP/meeting.json" <<JSON
{"meeting":{"lat":37.5123,"lng":127.0456,"name":"검사약속","by":"서버검사","at":$now}}
JSON
expect_code "약속 장소 넣기" 200 "$(req PATCH "$BASE/rooms/$CODE.json" "$TMP/meeting.json")"
expect_code "약속 장소 읽기" 200 "$(req GET "$BASE/rooms/$CODE.json")"
expect_body "약속 장소 이름" '"name":"검사약속"'
printf '{"meeting":null}' > "$TMP/meeting-clear.json"
expect_code "약속 장소 지우기(null)" 200 "$(req PATCH "$BASE/rooms/$CODE.json" "$TMP/meeting-clear.json")"
req GET "$BASE/rooms/$CODE.json" > /dev/null
if grep -q '"meeting"' "$TMP/body.json"; then no "약속 장소가 지워져야 한다"; else ok "약속 장소가 지워졌다"; fi

# ─────────────────────────────────────────── 3) 멤버
cat > "$TMP/member.json" <<JSON
{"name":"검사","color":"#E5C158","lat":37.5,"lng":127.0,"battery":80,"sharing":true,"speedKmh":42.3,"staySince":$now,"at":$now}
JSON
expect_code "멤버 위치 올리기" 200 "$(req PUT "$BASE/rooms/$CODE/members/$DEVICE.json" "$TMP/member.json")"
expect_code "멤버 목록 읽기" 200 "$(req GET "$BASE/rooms/$CODE/members.json")"
expect_body "멤버 이름" '"name":"검사"'
expect_body "멤버 속도" '"speedKmh":42.3'

# ─────────────────────────────────────────── 4) 채팅
cat > "$TMP/chat.json" <<JSON
{"senderId":"$DEVICE","senderName":"검사","senderColor":"#E5C158","text":"왕복 검사","createdAtMs":$now}
JSON
expect_code "채팅 보내기" 200 "$(req PUT "$BASE/rooms/$CODE/messages/b$(printf '%019d' $((9223372036854775807 - now)))-CHK001.json" "$TMP/chat.json")"
expect_code "채팅 조회(orderBy key)" 200 "$(req GET "$BASE/rooms/$CODE/messages.json?orderBy=%22%24key%22&limitToFirst=40")"
expect_body "채팅 본문" '"text":"왕복 검사"'

# v1.1.1 — 앱은 최근 글을 **[limitToFirst]** 로 받는다. 키가 '뒤집은 시각'이라 키 오름차순 =
# 최신 순서이기 때문이다. 실제 서버가 그 쿼리를 받아 주는지, 최신 글이 먼저 오는지,
# 그리고 v1.1.0 의 옛 주소(조건을 `&` 로 이어 붙임)가 404 였는지(=채팅이 안 되던 원인)를 본다.
for n in 1 2 3; do
  t=$(( now - (4 - n) * 1000 ))
  cat > "$TMP/chat$n.json" <<JSON
{"senderId":"$DEVICE","senderName":"검사","senderColor":"#E5C158","text":"글$n","createdAtMs":$t}
JSON
  req PUT "$BASE/rooms/$CODE/messages/b$(printf '%019d' $((9223372036854775807 - t)))-CHK00$n.json" "$TMP/chat$n.json" > /dev/null
done
expect_code "최근 글 조회(limitToFirst) — 앱이 쓰는 쿼리" 200 \
  "$(req GET "$BASE/rooms/$CODE/messages.json?orderBy=%22%24key%22&limitToFirst=2")"
if python3 - "$TMP/body.json" <<'PY'
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
keys = list(d.keys())
texts = [d[k].get("text") for k in keys]
# 키 오름차순 그대로이고, 가장 최근 글(왕복 검사) → 그다음(글3) 순서여야 한다
sys.exit(0 if keys == sorted(keys) and texts == ["왕복 검사", "글3"] else 1)
PY
then ok "limitToFirst 는 최신 글부터 준다 (왕복 검사 → 글3)"; else no "limitToFirst 순서가 최신부터가 아니다"; sed 's/^/        /' "$TMP/body.json" | head -3; fi
expect_code "옛 방식(조건을 &로 이음)은 404 — v1.1.0 채팅이 안 되던 원인" 404 \
  "$(req GET "$BASE/rooms/$CODE/messages.json&orderBy=%22%24key%22&limitToFirst=2")"
req GET "$BASE/rooms/$CODE/messages.json?orderBy=%22%24key%22&limitToLast=2" > /dev/null
if grep -q '"text":"글1"' "$TMP/body.json" && grep -q '"text":"글2"' "$TMP/body.json"; then
  ok "limitToLast 는 가장 오래된 글부터 (v1.1.0 이 '최근 1건'으로 옛 글을 본 이유)"
else
  no "limitToLast 가 옛 글부터 주지 않는다"; sed 's/^/        /' "$TMP/body.json" | head -3
fi

# ─────────────────────────────────────────── 5) 무전
# 3바이트짜리 가짜 음성(base64) — 실제 앱은 AAC 20~30KB 를 보낸다
cat > "$TMP/radio.json" <<JSON
{"from":"$DEVICE","name":"검사","color":"#E5C158","sentAt":$now,"durMs":2400,"audio":"QUJD"}
JSON
expect_code "무전 올리기" 200 "$(req PUT "$BASE/rooms/$CODE/radio/b$(printf '%019d' $((9223372036854775807 - now)))-RAD001.json" "$TMP/radio.json")"
expect_code "무전 목록 읽기" 200 "$(req GET "$BASE/rooms/$CODE/radio.json?orderBy=%22%24key%22&limitToFirst=12")"
expect_body "무전 음성" '"audio":"QUJD"'
expect_body "무전 길이" '"durMs":2400'

# ─────────────────────────────────────────── 6) 정리
expect_code "무전 지우기" 200 "$(req DELETE "$BASE/rooms/$CODE/radio.json")"
expect_code "멤버 나가기" 200 "$(req DELETE "$BASE/rooms/$CODE/members/$DEVICE.json")"
expect_code "방 정리" 200 "$(req DELETE "$BASE/rooms/$CODE.json")"
req GET "$BASE/rooms/$CODE.json" > /dev/null
if [ "$(tr -d '[:space:]' < "$TMP/body.json")" = "null" ]; then ok "방이 지워졌다"; else no "방이 아직 남아 있다"; fi

say ""
if [ "$FAIL" -eq 0 ]; then
  say "RTDB 왕복 검사 ${PASS}개 모두 통과"
  exit 0
fi
say "${FAIL}개 실패"
exit 1
