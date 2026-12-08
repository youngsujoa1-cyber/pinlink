# PinLink — 실시간 위치 공유 (PinLink · real-time location sharing)

친구·가족·동료가 **6자리 방 코드**로 같은 방에 들어와 서로의 위치를 한 지도에서 보는 안드로이드 앱입니다.
플레이스토어 출시와 AdMob 광고 수익화를 전제로 만들었고, v1.1.0 부터 첫 실행에서 **12개 언어**(한국어·영어·일본어·중국어·스페인어·포르투갈어·프랑스어·독일어·인도네시아어·베트남어·힌디어·아랍어)와 **기기 언어 따르기**를 원형 국기 카드로 고릅니다.

- 패키지 `com.youngsu.pinlink` · versionCode `17` · versionName `1.1.4` · minSdk 26 / targetSdk 36
- 지도(하이브리드): **국내는 네이버 지도(JavaScript API v3, WebView)**, **해외는 CARTO 512×512(@2x) 베이스맵**(Canvas 직접 그리기)으로 자동 전환합니다. 대한민국 범위(위도 33.0~38.9, 경도 124.5~132.0)면 네이버, 그 밖이거나 네이버 지도가 뜨지 않으면 CARTO — 지금 떠 있는 지도는 화면 우측 상단 배지(`NAVER` / `CARTO`)에 표시합니다. 어두운/밝은 지도는 두 지도 모두에서 1탭 전환되고 고른 스타일은 앱에 저장됩니다. 네이버 키(`NAVER_MAP_CLIENT_ID`)가 없으면 전 세계를 CARTO 로만 그립니다.
- 동기화: **Firebase Realtime Database REST**(`HttpURLConnection`, 외부 SDK 없음)가 기본 통로입니다 — PinLink 전용 무료 프로젝트 `pinlink-live` 의 RTDB(싱가포르 `asia-southeast1`, Spark 월 10GB)를 씁니다. RTDB 가 없거나 막히면(404·권한) 이번 실행에서 **Firestore REST** 로 자동 폴백하고, 키가 비어 있는 빌드는 데모 모드(친구 2명 시뮬레이션)로 내려갑니다.
- 위치(v1.0.11): **Google Play Services 정밀 융합 위치**(`play-services-location` 21.0.1 · `FusedLocationProviderClient`, `PRIORITY_HIGH_ACCURACY` 2.5초·최소 이동 0m)를 1순위로 쓰고, Play Services 가 없는 기기에서는 기존 `LocationManager`(시스템 융합 · GPS · 기지국)로 돌아갑니다. 최근 2분 안에 정밀 위치(≤50m)가 있었으면 기지국 대략 위치(>150m)는 버립니다.

## 기능

| 영역 | 내용 |
| --- | --- |
| 첫 실행 (v1.1.0) | 언어 선택 카드 — **기기 언어 따르기 + 12개 언어**(한국어 / English / 日本語 / 中文 / Español / Português / Français / Deutsch / Bahasa Indonesia / Tiếng Việt / हिन्दी / العربية)를 **원형 국기**로 보여 주고, 아랍어는 오른쪽→왼쪽(RTL)으로 그립니다. 고른 언어는 `locales_config` 와 같은 목록이라 시스템 언어 설정에도 그대로 나옵니다 |
| 방 | 닉네임·아바타 색 설정 → 새 방(6자리 코드) 만들기 / 코드로 참여, 코드 복사·공유(초대 문구) |
| **여러 방 동시 참여 (v1.1.0)** | 가족방·대리방처럼 **방을 최대 5개까지 함께** 들고 있을 수 있습니다. 지도·방·채팅 화면 위쪽 칩(`FAMLY1` `DAERI8` `+`)으로 활성 방을 즉시 바꾸고, **방마다 공유 모드·채팅·약속 장소·무전**이 따로 유지됩니다. 한 방을 나가도 보던 방이 아니면 그대로 있고, 보던 방을 나가면 다음 방으로 넘어갑니다. 방 목록 카드에 `보는 중`·남은 시간(`8시간 · 7:59:58`)·나가기가 보입니다 |
| **인터넷 무전 (v1.1.0, v1.1.1 수정)** | 지도 오른쪽 아래 **꾹 눌러 말하는(PTT) 마이크 버튼**. 누르고 있는 동안만 녹음(AAC, 최대 15초)해 방 멤버에게 보내고, 받은 무전은 자동으로 이어서 재생합니다. **v1.1.1** — 녹음 입력을 통화 전용(`VOICE_COMMUNICATION`)에서 **일반 `MIC`(실패하면 `DEFAULT`)** 로 바꿔, 내비·통화 앱이 오디오를 잡고 있어도 마이크가 살아납니다. 재생은 **블루투스 통화 기기(헬멧·이어폰)가 있을 때만** 통화 쪽(SCO)으로, 없으면 **스피커(미디어)** 로 크게 냅니다(예전에는 늘 통화 모드라 수화부에서 작게 들렸습니다). 마이크 권한이 없을 때 버튼이 '누르는 중'으로 굳던 문제도 고쳤습니다. 서버에는 최근 12개만 남기고 오래된 것은 지웁니다. 설정에서 자동 재생을 끄면 메시지를 눌러 들을 수 있습니다 |
| **채팅·무전 첫 글부터 (v1.1.1)** | ① **실기기에서 채팅이 한 번도 안 되던 문제** — 최근 글을 확인하는 주소가 키가 없을 때 `messages.json&orderBy=…`(`?` 대신 `&`)로 나가 서버가 **404** 를 돌려줬고, 조회 조건도 `limitToLast`(가장 **오래된** 글부터)여서 늘 옛 글을 '최신'으로 비교했습니다. 조건 URL 을 `?` 로 시작하게 고치고 **`orderBy="$key"&limitToFirst`** 로 바꿔 최근 글을 먼저 받습니다(키가 '뒤집은 시각'이라 키 오름차순 = 최신). 새 글 감지·전체 다시 받기·내가 보낸 글 즉시 표시·지도 아래 채팅창까지 전 경로를 다시 점검했습니다. ② **앱을 다시 열면 예전 자리에 멈춰 있던 문제** — 돌아올 때 내 GPS 를 한 번 새로 받고, 공유 중인 방마다 지금 좌표를 곧바로 올리며, 동료 위치·방 문서·채팅·무전을 바로 새로 받습니다. 지도는 **나와 동료가 모두 보이는 중심·배율**로 저절로 맞춰지고(따라가기 켜짐), `현위치` 버튼은 '나만 따라가기'로 돌아갑니다 |
| **핀 아래 상시 속도 (v1.1.0)** | 핀을 **누르지 않아도** 내 점·상대방 핀의 이름표에 `홍 · 42 km/h` 처럼 속도가 늘 함께 붙습니다(네이버 지도 HTML `labelHtml` + CARTO 지도 `MemberMapView` 둘 다). 서 있는 사람은 골드 대신 회색 `정지`(언어별 번역)로 바뀌고, 300km/h 를 넘는 GPS 튐은 300 으로 자릅니다 |
| **종료 버튼 (v1.1.1)** | 지도 위쪽 방 칩 줄 오른쪽 끝과 설정 맨 아래에 **`종료`** 버튼(가로 한 줄, 아이콘+글자)이 있습니다. 누르면 확인 창을 한 번 띄운 뒤 **위치 공유 중지 → 포그라운드 서비스·알림 정지 → 위치 측정·무전·폴링 타이머 정지 → 액티비티·태스크 종료**까지 한 번에 처리합니다. 방·채팅·약속 장소는 남으므로 다시 열면 그대로이고 위치만 '숨김'에서 시작합니다(자동 재개 없음). 12개 언어 모두 번역 |
| 공유 모드 | 계속 공유(상시 백그라운드) · 1시간 · 3시간 · 8시간 · 24시간 · 일시정지(내 위치 숨기기). 시간이 끝나면 스스로 멈춤 |
| 백그라운드 | `foregroundServiceType="location"` 포그라운드 서비스 + 계속 뜨는 알림(중지 버튼). 앱을 닫아도 공유 |
| 정책 | 백그라운드 위치를 요청하기 전 **명시적 안내(Prominent Disclosure)** 필수, 동의 전에는 시스템 권한 창을 띄우지 않음 |
| 지도 | 멤버별 핀(이름·색·첫 글자, 오래된 핀은 흐리게), 내 위치 점, 내 위치로 이동 버튼, 멤버/칩을 누르면 그 멤버로 이동. 국내는 네이버 지도, 해외는 CARTO 지도로 자동 전환 |
| 약속 장소 | 지도 정중앙 핀으로 집결 장소를 찍고 이름을 붙여 방 전체에 공유 / 지우기 · 지도를 **길게 누르면** 그 자리에 바로 약속 핀 |
| 속도·체류 (v1.0.5) | GPS 속도를 km/h 로 환산해 내 속도 칩(`42 km/h`)·멤버 카드·방 목록에 표시. 2km/h 미만은 정지로 보고 **머문 시간**(`12분째 머무름`, 1분 미만 `방금 도착`)으로 바뀝니다. 70m 넘게 벗어나거나 움직이면 체류 시간이 새로 시작되고, Firestore `staySince` 로 함께 동기화됩니다 |
| **방 채팅 (v1.0.6)** | 방 안 사람들끼리 실시간 대화. 하단 `채팅` 탭 + 지도 우상단 채팅 버튼·방 화면 채팅 카드로 열고, 열어 둔 동안 3초마다 새 메시지를 확인합니다. 내 말풍선은 오른쪽 골드, 남의 말풍선은 왼쪽 유리판 + 아바타 색. 읽지 않은 메시지는 탭 배지(`9+`)·지도 버튼 배지·방 카드에 표시되고, 한 건 500자까지. 위치를 숨겨도 대화는 계속됩니다 |
| 디자인 (v1.0.5) | 딥 옵시디언/차콜 글라스 + 샴페인 골드 · 플래티넘 · 시안 포인트. 지도 위 칩은 반투명 다크 글라스 + 1dp 테두리. 아바타 색 팔레트도 샴페인·플래티넘·시안 톤으로 교체(예전 기본 민트는 한 번만 새 기본값으로 이동) |
| 광고 | 화면 최하단 배너(콘텐츠 → 하단 탭 바 → 배너), 방 생성·참여 직후 전면 광고(3분 쿨다운). Google 공식 테스트 ID |
| **방장 내보내기 (v1.0.7)** | 방을 만든 기기가 **방장**이 됩니다(멤버 행에 `방장` 배지). 방장에게만 다른 멤버 행에 `내보내기` 버튼이 보이고, 누르면 `"{이름} 님을 방에서 내보낼까요?"` 확인 창을 거칩니다. 내보낸 기기는 서버 방 문서 `kickedIds` 에 남아 **위치를 다시 올려도 보안 규칙이 403 으로 막습니다**(재입장 차단). 내보내진 폰은 다음 폴링(최대 24초, 숨김 상태 20초)에서 즉시 공유를 멈추고 방에서 나간 뒤 "방장에 의해 방에서 나갔어요" 안내를 보여 줍니다 |
| **지도 아래 채팅 (v1.0.7)** | 지도를 보면서 바로 대화할 수 있게 `지도` 탭 지도 영역 **아래**에 방 채팅창(최근 30건·입력줄·전송)을 붙였습니다. 헤더를 누르면 접기/펼치기, `크게 보기`로 채팅 탭 이동. 펼쳐져 있는 동안은 새 메시지를 읽음으로 쳐서 하단 배지와 상태가 함께 줄어듭니다 |
| **서버 사용량 절약 (v1.0.9)** | Firebase 무료 한도(Spark: **하루 읽기 5만·쓰기 2만**)가 여러 대를 켜 두자 하루 만에 차서(`429 RESOURCE_EXHAUSTED`), 화면을 보고 있을 때의 반응 속도는 그대로 두고 **낭비 요청만** 줄였습니다. 내 위치는 **5m 이상 움직였거나 30초가 지났을 때만**(화면 꺼짐: 15m/45초) 올리고, 화면이 켜져 있으면 채팅 2.5초(접힘 8초)·멤버 위치·방 문서 6초, **꺼지면 채팅·멤버 60초·방 문서(종료·내보내기 확인) 30초**로 확인합니다. 429 를 받으면 **30초(다시 걸리면 60초) 쿨다운**으로 요청을 멈추고 안내도 10분에 한 번만 띄웁니다 |
| **반응 속도 (v1.0.8)** | 화면이 켜져 있을 때는 **1초 틱**으로 돌며 채팅 **1.5초**·멤버 위치 **3초**·방 문서(약속 장소·방장 내보내기) **3초**·내 위치 **3초**마다 확인합니다(v1.0.7 은 틱이 5초 고정이라 실제로는 채팅 5초·위치 10초·약속 장소 **최대 30초**였습니다). **약속 장소는 찍는 즉시 내 화면에 깃발이 뜨고**(서버 응답을 기다리지 않음, 실패하면 되돌리고 안내), 앱으로 돌아오면 5초를 기다리지 않고 바로 한 번 확인합니다. 화면이 꺼져 있으면 기존 5초 틱·위치 8초·방 24초로 배터리를 아낍니다 |
| 오류 수정 (v1.0.7) | ① **네이버 지도에 다른 멤버 핀이 하나도 안 보이던 문제**: `NaverMapView` 가 배열 리터럴(`PinLink.setMembers([{…}])`)을 넘기는데 지도 페이지는 `JSON.parse` 를 먼저 불러 배열이 `"[object Object]"` 가 되며 `SyntaxError` → 멤버 목록이 빈 배열로 덮였습니다. 배열이면 그대로 받도록 고치고 지도 JS 검사에 **배열 인자 회귀 검사**를 추가했습니다. ② **3버튼 내비게이션 바 폰에서 하단 탭이 빈칸으로 사라지던 문제**: `BottomNavigationView` 가 시스템 하단 인셋(약 48dp)을 자기 `paddingBottom` 으로 한 번 더 먹어 64dp 중 대부분이 패딩이 됐습니다. 탭 바는 인셋을 먹지 않게 막고 배너에서만 먹입니다 |
| **핀 선명화 · 위치 자동 추적 (v1.0.10)** | ① 밝은 지도 위에서 상대방 핀(`홍`)이 연분홍 반투명으로 거의 사라지던 문제 — 아바타 파스텔 색을 **채도를 올린 선명한 색**(`core/PinColors`: 연분홍 `#F2A9B4` → 핫핑크 `#FF2E63`, 라벤더 → `#7C3AED`, 제이드 → `#059669` …)으로 바꾸고 **흰 3px 테두리 + 진한 그림자 + 글자 그림자**로 밝은/어두운 지도 어디서나 또렷하게. 오래된 핀은 투명도 대신 **채도를 낮춰**(`stale`) 표시합니다. ② **핀이 안 움직이던 문제** — 위치 요청을 GPS 한 곳에만 걸어 두고 재시도가 없었습니다. 이제 **융합(fused)·GPS·네트워크를 각각** 걸고, 20초 넘게 측정이 없으면 **15초마다 한 번씩 강제로 다시 받습니다**(`getCurrentLocation`). 내 파란 점·남의 핀은 측정이 올 때마다 **바로** 지도로 갑니다. ③ 지도 우측 아래 `◉` 버튼과 설정 `지금 위치 다시 받기` 가 실제로 **새 측정 → 서버 업로드 → 남의 위치 새로 받기**를 합니다. ④ 설정 → 동기화 진단에 **마지막 GPS 수신 시각·제공자·정확도·등록된 제공자**를 표시 |
| **정밀 융합 위치 · 기지국 튐 방지 (v1.0.11)** | ① 같은 자리에 있는 두 기기 중 한 대(`홍`)가 지도에서 **약 840m 옆**에 뜨던 문제 — Android 기본 `LocationManager` 만 써서 GPS 가 약해진 순간 통신사 기지국 삼각측량(오차 수백m~1km)이 그대로 좌표가 됐습니다. 카카오맵과 같은 **Google Play Services 융합 위치**(Wi-Fi + GPS + 기지국, `PRIORITY_HIGH_ACCURACY` 2.5초)를 1순위로 붙였습니다. ② 그래도 들어오는 기지국 값은 **최근 2분 안에 정밀 위치(≤50m)가 있었으면 무시**하고(±60m Wi-Fi 융합 값도 지킵니다), 2분 넘게 좋은 위치가 없었으면 받아들여 핀이 멈추지 않게 합니다. ③ 위치가 아직 하나도 없을 때만 대략 위치를 임시 첫 핀으로 쓰고 **정확도(`±840m`)를 설정 → 동기화 진단 로그에 남깁니다**. ④ 제공자별 '마지막 위치'를 고를 때도 **기지국 값이 더 새것이어도 정밀한 GPS 를 먼저** 씁니다 |
| 정보 | 개인정보 처리방침(한국어/영어) 앱 내 WebView + `docs/privacy.html` |

## 빌드

```bash
export JAVA_HOME=/workspace/buildenv/jdk-17.0.21.1+2
export GRADLE_USER_HOME=/workspace/buildenv/gradle-home
export PATH="$JAVA_HOME/bin:$PATH"

./gradlew --offline lintDebug assembleDebug     # APK: app/build/outputs/apk/debug/app-debug.apk
bash tools/logic-check/run.sh                   # 순수 로직 검사(방 코드·만료·거리·속도·체류·Firestore 직렬화)
bash tools/server-check/run.sh                  # 실서버 왕복 검사(방·약속·멤버 8필드·규칙 거부)
python3 tools/map-js-check/check.py             # 지도 페이지 JS 검사(pip install dukpy 필요)
```

`local.properties`(저장소에 올리지 않음):

```properties
sdk.dir=/workspace/buildenv/android-sdk
FIREBASE_PROJECT_ID=pinlink-live         # 기본값도 pinlink-live
FIREBASE_API_KEY=AIzaSy…                 # 비어 있으면 데모 모드(저장소에는 올리지 않음)
CARTO_KEY=cb1_...                          # CARTO 베이스맵 키(@2x 고해상도 타일). 없으면 OpenStreetMap
NAVER_MAP_CLIENT_ID=…                      # 네이버 클라우드 플랫폼 Dynamic Map 키(국내 지도). 없으면 전부 CARTO
```

## 실서버 동기화 (v1.0.3 부터 연결됨)

PinLink 전용 **무료 Firebase 프로젝트**(Spark, 결제수단 등록 없음)에 실제로 붙어 있습니다.

| 항목 | 값 |
| --- | --- |
| 프로젝트 ID | `pinlink-live` (프로젝트 번호 635104722751) |
| Firestore | `(default)` · 리전 `asia-northeast3`(서울) · Native 모드 |
| 웹 앱 ID | `1:635104722751:web:2d5d712556823017f45d8a` |
| 콘솔 | <https://console.firebase.google.com/project/pinlink-live/firestore> |
| REST 베이스 | `https://firestore.googleapis.com/v1/projects/pinlink-live/databases/(default)/documents` |

- `local.properties` 의 `FIREBASE_PROJECT_ID`·`FIREBASE_API_KEY` 가 `BuildConfig` 로 들어가고, 앱은 자동으로 REST 동기화로 동작합니다(설정 화면 "실시간 동기화: 서버 연결됨"). 키가 비면 데모 모드.
- API 키는 Google Cloud 콘솔에서 **Cloud Firestore API 전용**으로 제한했습니다(다른 API 호출은 거부). Android 앱 제한(패키지·SHA-1)은 순수 `HttpURLConnection` 호출에 헤더가 실리지 않아 걸면 호출이 깨지므로 걸지 않았습니다.
- 키를 줄여도 공개 규칙 때문에 **키 없이도 REST 호출은 통과**합니다. 실제 방어선은 아래 보안 규칙입니다.

게시된 보안 규칙 **v1.0.7**(콘솔에는 한 줄로 저장됩니다 — 편집기가 줄바꿈을 합치고 `//` 주석 뒤를 먹으므로 주석 없이 올립니다. 원본: `firestore.rules`, 콘솔용 한 줄: `firestore.rules.oneline`):

```javascript
rules_version = '2';

service cloud.firestore {
  match /databases/{database}/documents {

    function okCode(c) {
      return c is string && c.matches('^[A-Z0-9]{6}$');
    }

    function kicked(c, d) {
      return exists(/databases/$(database)/documents/rooms/$(c))
        && ('kickedIds' in get(/databases/$(database)/documents/rooms/$(c)).data)
        && (d in get(/databases/$(database)/documents/rooms/$(c)).data.kickedIds);
    }

    match /rooms/{code} {
      allow read: if true;
      allow create, update: if okCode(code) && request.resource.data.size() <= 16
        && request.resource.data.code == code
        && (!request.resource.data.keys().hasAny(['owner'])
            || (request.resource.data.owner is string && request.resource.data.owner.size() <= 40))
        && (!request.resource.data.keys().hasAny(['meetingName'])
            || (request.resource.data.meetingName is string && request.resource.data.meetingName.size() <= 60))
        && (!request.resource.data.keys().hasAny(['meetingBy'])
            || (request.resource.data.meetingBy is string && request.resource.data.meetingBy.size() <= 40))
        && (!request.resource.data.keys().hasAny(['hostDeviceId'])
            || (request.resource.data.hostDeviceId is string && request.resource.data.hostDeviceId.size() <= 64))
        && (!request.resource.data.keys().hasAny(['kickedIds'])
            || (request.resource.data.kickedIds is list && request.resource.data.kickedIds.size() <= 20));
      allow delete: if false;   // 방 문서는 앱에서 지우지 않는다(남용 방지)

      match /members/{deviceId} {
        allow read: if true;
        allow create, update: if okCode(code) && request.resource.data.size() <= 8
          && !kicked(code, deviceId)
          && request.resource.data.lat is number && request.resource.data.lat >= -90 && request.resource.data.lat <= 90
          && request.resource.data.lng is number && request.resource.data.lng >= -180 && request.resource.data.lng <= 180
          && (!request.resource.data.keys().hasAny(['name'])
              || (request.resource.data.name is string && request.resource.data.name.size() <= 40));
        allow delete: if true;  // 나가기 · 방장의 내보내기(멤버 문서 정리)
      }

      match /messages/{msgId} {
        allow read: if true;
        allow create: if okCode(code)
          && request.resource.data.size() <= 5
          && request.resource.data.senderId is string
          && request.resource.data.senderId.size() > 0 && request.resource.data.senderId.size() <= 64
          && request.resource.data.text is string
          && request.resource.data.text.size() > 0 && request.resource.data.text.size() <= 500
          && request.resource.data.createdAtMs is int && request.resource.data.createdAtMs > 0
          && !kicked(code, request.resource.data.senderId)
          && (!request.resource.data.keys().hasAny(['senderName'])
              || (request.resource.data.senderName is string && request.resource.data.senderName.size() <= 40))
          && (!request.resource.data.keys().hasAny(['senderColor'])
              || (request.resource.data.senderColor is string && request.resource.data.senderColor.size() <= 9));
        allow update: if false;  // 보낸 메시지는 고칠 수 없다
        allow delete: if false;  // 방 대화를 지우지 못하게 한다
      }
    }

    match /{document=**} { allow read, write: if false; }
  }
}
```

문서 모양:

```
rooms/{code}                     code, owner, createdAt, active, meetingLat/Lng/Name/By/At, hostDeviceId, kickedIds[]  (v1.0.7)
rooms/{code}/members/{deviceId}  name, color, lat, lng, battery, sharing, speedKmh, staySince
rooms/{code}/messages/{msgId}    senderId, senderName, senderColor, text, createdAtMs  (v1.0.6)
```

> **멤버 문서는 정확히 8필드**입니다. 게시된 규칙이 `request.resource.data.size() <= 8` 이라 9번째 필드를 보내면 403 입니다(v1.0.5 실서버 확인). 그래서 v1.0.5 에서 `moving`(속도로 계산)과 `updatedAt`(문서의 `updateTime` 사용)을 문서에서 빼고 `speedKmh`·`staySince` 를 넣었습니다 — **규칙은 바꾸지 않아도 됩니다.**

> **주의 (PATCH 는 문서 전체를 교체한다)**: Firestore REST 의 `PATCH` 는 `updateMask` 를 붙이지 않으면 문서를 통째로 갈아엎습니다. v1.0.2 까지 `setMeeting` 이 마스크 없이 보내서 **약속 장소를 찍으면 방 문서의 `code`·`owner`·`createdAt` 이 지워지고, 약속을 지우면 방 문서가 빈 문서가 됐습니다.** v1.0.3 에서는 `FirestoreCodec.meetingMaskQuery()`(`updateMask.fieldPaths=meetingLat&…`)를 항상 붙여 약속 필드만 바꿉니다.

## 구조

```
app/src/main/java/com/youngsu/pinlink/
  core/PinLogic.kt          방 코드·공유 시간·거리·움직임·Firestore 직렬화 (안드로이드 없음 → JVM 검사)
  data/AppPrefs.kt          프로필·방·공유 모드 저장
  data/AppLanguage.kt       앱 언어(6개)
  data/PinCloud.kt          SyncEngine — CloudEngine(Firestore REST) / DemoEngine(시뮬레이션), 실패 사유(SyncFault)
  data/SyncLog.kt           최근 120줄 통신 기록(설정 → 동기화 진단)
  data/PinSession.kt        앱 상태 한 곳: 위치 요청·8초 업로드·폴링·만료 처리
  location/ShareService.kt  포그라운드 서비스 + 알림(중지 버튼)
  core/QuitFlow.kt          '종료' 때 무엇을 내릴지 정하는 순수 로직(단위 테스트 QuitFlowTest)
  review/InAppReview.kt     Google Play 인앱 리뷰(별점 팝업) — PlayCore 없으면 조용히 넘어감
  map/MapTileProvider.kt    OSM 타일 다운로드·메모리/디스크 캐시
  map/MapRegion.kt          국내/해외 판별 + 네이버·CARTO 전환 규칙 (안드로이드 없음 → JVM 검사)
  ui/widget/MemberMapView.kt  CARTO 지도 그리기(팬·핀치·핀 탭·약속 장소 핀·고정 핀·길게 누르기)
  ui/widget/NaverMapView.kt   네이버 지도 WebView + JS 브리지(중심·핀 탭·길게 누르기·실패 알림)
  ui/widget/HybridMapView.kt  두 지도를 한 API 로 — 국내/해외에 따라 자동 전환
  assets/naver_map.html       네이버 지도 페이지(핀·내 위치·깃발·고정 핀·다크 모드는 CSS 색반전)
  ui/StayText.kt            체류 시간 문구(방금 도착 / 12분째 머무름)
  ui/MainActivity.kt        탭(지도·방·채팅·설정) + 배너 + 권한 흐름 + 전면 광고 + 실패 사유 토스트 + 채팅 배지
  ui/ChatScreen.kt          방 채팅 화면(말풍선·날짜 구분·입력·읽지 않음) — v1.0.6
  ui/MapScreen · RoomScreen · SettingsScreen · Dialogs · Onboarding · PrivacyActivity
```

## 개인정보 처리방침

- 앱 안: 설정 → 개인정보 처리방침 (`app/src/main/assets/privacy.html`)
- 웹 게시용: `docs/privacy.html` (GitHub Pages 등에 그대로 올리면 한국어/영어 전환 가능)
- 공개 주소(GitHub Pages `main` → `/docs` 활성화 후)
  - 앱 소개: <https://youngsujoa1-cyber.github.io/pinlink/>
  - 개인정보 처리방침: <https://youngsujoa1-cyber.github.io/pinlink/privacy.html> — Play Console 개인정보 처리방침 URL 로 넣을 주소
  - `app-ads.txt`: <https://youngsujoa1-cyber.github.io/pinlink/app-ads.txt> (AdMob 크롤러가 보는 도메인 루트는 `youngsujoa1-cyber.github.io` 라서, 루트 저장소 `youngsujoa1-cyber.github.io` 에도 같은 파일이 있어야 인증된다)

## 검증한 것 / 못 한 것

- v1.1.4 (2026-12-08) — 실기기 제보 3건 수정
  - **약속 장소 카드의 멤버 ID 노출** — `meetingBy` 에 멤버 ID(`dev-mina`)가 저장돼 `Set by dev-mina` 로 보이던 것을 `MeetingBy.displayName()` 이 지금 방 멤버의 **표시 이름**으로 바꾼다(`Mina님이 지정`). 이름을 바꾼 멤버는 최신 이름이 보이고, 나갔거나 모르는 ID 는 ID 를 절대 보여 주지 않고 `방 멤버가 지정` 으로 대체한다(ko·en·ja·zh·es 문구 추가).
  - **360dp 폭에서 지도 상단 칩이 겹침** — 상태 옆 '속도' 칩이 좁은 폭에서 두 줄로 접혀(높이 34dp) 아래 줄을 덮던 문제. 360dp 에서는 속도 칩을 접고(`fitsSpeedChip()` — 392dp 미만), 상태·방 코드·채팅·지도 출처·스타일 칩을 모두 한 줄로 고정했다. 또 지도 핀 이름표가 배너·칩 사이로 비쳐 글자가 겹쳐 보이지 않게 상단 칩 뒤에 그늘(`scrim_top`/`scrim_hold`/`scrim_mid`)을 깔았다.
  - **시작 시 채팅창 숨김** — 지도 화면의 방 채팅창이 늘 펼쳐져 있던 것을 **닫힌 채로 시작**하고, 지도 위 채팅 버튼을 눌렀을 때만 열고 닫는다(`MapChatPanel.shown`). 헤더의 '크게 보기'와 방 탭 채팅 카드는 그대로 채팅 탭으로 이어진다.
- `./gradlew testDebugUnitTest` — **16/16 통과**(`QuitFlowTest` 8 + v1.1.4 신규 `MeetingByTest` 8: ID→표시 이름·이름 그대로·나간 ID·빈 값·이름 변경)
- `bash tools/ui-smoke/run.sh` — v1.1.4 신규 화면 검사 **12개 통과**: `V114ScreenTest` 5(약속 장소 표시 이름·나간 ID 대체·채팅창 기본 숨김·버튼으로 열고 닫기·방 이동 뒤에도 닫힘), `V114NarrowScreenTest` 4(360dp 칩·배너 비겹침·모든 칩 한 줄·속도 칩 접힘), `V114WideScreenTest` 2(411dp 속도 칩 한 줄·비겹침), `V114PreviewTest` 1(미리보기 3장). 기존 검사도 그대로 통과하며, 채팅창 기본 상태를 확인하던 `MapChatTest`·`V111FixTest`·`V111PreviewTest` 는 **채팅 버튼을 눌러 연 뒤** 확인하도록 고쳤다.
  - 이 샌드박스(키 없는 데모 빌드)에서 `V111FixTest.pttRecordsAndSendsWithPermission` 과 `InstantMeetingTest.roomRefreshKeepsThePointWhileSaving` 은 **수정 전 v1.1.3 그대로에서도 똑같이 실패**한다(Firebase 키가 없어 무전이 '사용 불가'로 뜨는 환경 문제). 키가 있는 빌드에서 확인이 필요하다.
- `./gradlew lintDebug` — **error 0** · `assembleDebug` 통과 · `apksigner verify` → **Verifies (v2 true)**
- APK `downloads/PinLink-debug.apk` — versionCode **17** / **1.1.4**, 11,651,516 B, debug 서명(`CN=Android Debug`, 인증서 SHA-256 `a94cab89…b4de` — v1.1.1 debug APK 와 같은 키)
- 미리보기(360dp 1080×1920): `downloads/PinLink-v1.1.4-meeting-name.png`(약속 장소 `Mina님이 지정`) · `PinLink-v1.1.4-map-360dp-chat-hidden.png`(칩 한 줄·채팅창 닫힘) · `PinLink-v1.1.4-map-360dp-chat-open.png`(채팅 버튼으로 연 모습)

- v1.1.3 (2026-12-05) — **지도 타일이 뜨기 전 빈 자리의 바탕색** 수정 (실기기 제보: 밝은 지도에서 검게, 어두운 지도에서 하얗게 비침)
- `assets/naver_map.html`·`NaverMapView` — 바탕을 스타일별로 나눴다: 밝은 지도 `#EDEBE4`(html·body·`#map`·지도 옵션 `background`·WebView 바탕), 어두운 지도 `body.dark #0E1520`. 어두운 지도는 `#map` 만 색반전하므로 밝은 바탕 `#EDEBE4` 가 `#12141B` 계열 어두운 바탕으로 반전된다. 중심 이동·확대 애니메이션 `duration` 420ms → **240ms**(타일 공백이 드러나는 시간 단축)
- `./gradlew lintDebug` — **error 0 · warning 21** · `assembleDebug` 통과
- `python3 tools/map-js-check/check.py` — **59개 통과**(바탕색 `#EDEBE4`·`body.dark`·240ms·반전 범위 5개 추가) · `bash tools/logic-check/run.sh` — **520 PASS / 0 FAIL**
- `bash tools/ui-smoke/run.sh` — **60개 통과**(`V113BackdropTest` 3개: 밝은/어두운 바탕·스타일 전환 시 WebView 바탕 동기화)
- APK `downloads/pinlink.apk` — versionCode **16** / **1.1.3**, 11,514,223 B, debug 서명(`CN=Android Debug`, 인증서 SHA-256 `b726a105…b6f2cd` — v1.1.2 APK 와 같은 키, 덮어 설치 가능)
- 기기에서 직접 확인하지 못한 것: 실제 손가락 확대·이동 중 타일 공백이 얼마나 덜 보이는지(색 값·애니메이션 길이만 바꿨다)
- v1.1.1 (2026-12-01) — **채팅·무전·복귀 수정(11-30) + 종료 버튼(`8da5fdf`, 12-01) + 인앱 리뷰** 병합 빌드
- `./gradlew testDebugUnitTest` — 단위 테스트 **8/8**(`QuitFlowTest`: 종료 시 공유 중지·서비스 정지·화면 종료·자동 재개 없음)
- `./gradlew lintDebug` — **error 0 · warning 21** · `assembleDebug` · `bundleRelease`(Topster 업로드 키 서명, `CN=Topster` 확인) 통과
- `bash tools/ui-smoke/run.sh` — **57개 통과**(기존 46 + `QuitFlowTest` 8 + `V111ReviewTest` 3: 버전마다 한 번 게이트·주입 실행기·실패해도 안 죽음)
- 인앱 리뷰: '계속 공유'(ShareMode.ALWAYS)를 켠 순간 `AppPrefs.reviewAskedVersion` 으로 **versionCode 마다 한 번만** 요청, PlayCore 없는 기기에서는 조용히 넘어간다
- APK `downloads/pinlink.apk` — versionCode **14** / **1.1.1**, 11,513,331 B, debug 서명(`CN=Android Debug`, 인증서 SHA-256 `b726a105…b6f2cd` — 11-30 APK 와 동일) · AAB `downloads/pinlink-release.aab` — 6,651,413 B, `CN=Topster`
- v1.1.1 (2026-11-30) — `./gradlew lintDebug` **error 0 · warning 21**(v1.1.0 과 같음: 더 새 라이브러리 알림·미사용 리소스) · `assembleDebug` · `bundleRelease`(Topster 업로드 키 서명, `CN=Topster` 확인) 통과
- `bash tools/logic-check/run.sh` — v1.1.1 **520 PASS / 0 FAIL** (조건 URL `?` 조합·`limitToFirst`·`newestChatId`·무전 소리 길·`viewportFor` 함께 보기 20여 개 추가)
- `bash tools/rtdb-check/run.sh` — v1.1.1 실서버(RTDB `pinlink-live`) **30/30 통과** — `orderBy="$key"&limitToFirst` 가 **최신 글부터** 주고, v1.1.0 의 `…json&orderBy=…` 주소는 **404**(채팅이 안 되던 원인), `limitToLast` 는 가장 오래된 글부터 주는 것을 실제 서버로 확인
- `bash tools/server-check/run.sh` — v1.1.1 실서버 **33/33 통과** · `python3 tools/map-js-check/check.py` — **54개 통과**(함께 보기 `setFollowView` 6개 추가)
- `bash tools/ui-smoke/run.sh` — v1.1.1 **46개 통과**(`V111FixTest` 8개: 채팅 폴링→채팅창 반영·내 글 유지·MIC 우선 녹음·권한 없을 때 버튼 안 굳음·복귀 시 나+상대 자동 맞춤, `V111PreviewTest` 3개 포함)
- 미리보기: `downloads/pinlink-v111-map.png`(지도가 나+동료를 모두 담고 채팅창에 첫 글부터 보임) · `pinlink-v111-chat.png` · `pinlink-v111-radio.png`(누르는 동안 '말하는 중…')
- 기기에서 직접 확인하지 못한 것: 실제 마이크 소리 크기·블루투스 헬멧 재생, 두 대의 실제 폰 사이 왕복(서버 쿼리·Robolectric 까지만 확인), **종료 버튼 뒤 알림·최근 앱 목록 제거와 상대 폰의 '숨김' 전환**, **'계속 공유' 뒤 실제 별점 팝업이 뜨는지**(Play 스토어가 정한다)
- v1.1.1 (2026-12-01, `8da5fdf` 종료 버튼만 있던 상대 브랜치 단독 빌드) — `./gradlew testDebugUnitTest lintDebug assembleDebug` 통과: 단위 테스트 **8/8**, `lintDebug` **error 0 · warning 60**, `assembleDebug` 성공. APK `downloads/PinLink-debug.apk` — versionCode **14** / **1.1.1**, 11,488,719 B, debug 서명(`CN=Android Debug`, 인증서 SHA-256 `A9:4C:AB:89:…:B4:DE`)
- v1.1.0 (2026-11-29) — `./gradlew lintDebug` **error 0 · warning 21**(모두 경고: 더 새 라이브러리 알림·미사용 리소스) · `assembleDebug` · `bundleRelease` 통과
- `bash tools/logic-check/run.sh` — v1.1.0 **488 PASS / 0 FAIL** (v1.0.11 422 + 여러 방 21·RTDB 코덱 26·무전 10·핀 속도표 9)
- `bash tools/rtdb-check/run.sh` — v1.1.0 실서버(RTDB `pinlink-live`) **26/26 통과** (뿌리 차단 401 · 방/약속/멤버 9키/채팅 `orderBy=$key`/무전 base64 저장·조회·삭제·정리)
- `python3 tools/map-js-check/check.py` — v1.1.0 **48개 통과** (이름표 속도·내 점 라벨·라벨만 고칠 때 점이 하나인지 등 6개 추가) · `bash tools/ui-smoke/run.sh` — v1.1.0 **35개 통과**(V110PreviewTest 2개 포함)
- `./gradlew lintDebug` 통과 (v1.0.11: error 0 · warning 55 — 그중 42건은 "더 새 라이브러리/AGP 가 있다"는 GradleDependency·AndroidGradlePluginVersion 알림) · `assembleDebug` · `bundleRelease`
- `bash tools/logic-check/run.sh` — v1.0.11 **422 PASS / 0 FAIL** (정확도 필터 28개: 기지국 150m 경계·첫 위치 예외·2분 창 경계·정확도 모름·늦은 측정·마지막 위치 선택)
- `bash tools/server-check/run.sh` — v1.0.11 실서버 **33/33 통과**
- `python3 tools/map-js-check/check.py` — v1.0.11 **42개 통과** · `bash tools/ui-smoke/run.sh` — v1.0.11 **33개 통과**
- `./gradlew --offline lintDebug assembleDebug bundleRelease` 통과 (v1.0.10: lint error 0 · warning 52 — 그중 42건은 "더 새 라이브러리/AGP 가 있다"는 GradleDependency·AndroidGradlePluginVersion 알림, v1.0.9)
- `bash tools/logic-check/run.sh` — v1.0.9 **349 PASS / 0 FAIL** (위치 업로드 조건 15개·429 쿨다운 14개·폴링 주기 35개: 5m/30초·15m/45초 경계값, 처음 올리기, 시계 역행, 30초/60초 쿨다운 경계, 안내 10분 간격)
- `bash tools/server-check/run.sh` — v1.0.9 실서버 **33/33 통과**(19:41, 한도가 하루마다 초기화된 뒤). 같은 날 16:2x 에는 읽기(GET)가 `429 Quota exceeded` 로 막혀 **30/33** 이었습니다 — 이번 버전의 출발점(한도 소진)이고, 쓰기·규칙(403) 검사는 그때도 전부 통과했습니다
- `python3 tools/map-js-check/check.py` — v1.0.9 **33개 통과**
- `bash tools/ui-smoke/run.sh` — v1.0.9 **28개 통과** (환경의 스레드 한도가 빠듯해 `GRADLE_HEAP`·`TEST_HEAP` 을 낮춰 돌렸습니다)
- `./gradlew --offline lintDebug assembleDebug` 통과 (lint error 0 · warning 14, v1.0.8)
- `bash tools/logic-check/run.sh` — v1.0.8 **313 PASS / 0 FAIL** (폴링 주기 29개 추가: 화면 켜짐/꺼짐·채팅 보임/접힘별 틱·채팅·멤버·방 문서·업로드 주기, `isDue` 경계값·시계 역행, 저장 중 약속 장소 유지)
- `bash tools/server-check/run.sh` — v1.0.8 실서버 **33/33 통과** (v1.0.7 과 같은 검사 — 규칙은 바꾸지 않았습니다)
- `bash tools/ui-smoke/run.sh` — v1.0.8 **28개 통과** (새 3개: `InstantMeetingTest` — 약속 장소가 서버 응답 전에 반영, 저장 중 방 문서 폴링이 옛 값으로 되돌리지 않음, 화면 복귀 즉시 틱. v1.0.7 코드에서는 앞의 2개가 실패하는 것을 확인)
- `python3 tools/map-js-check/check.py` — v1.0.8 **33개 통과**
- `bash tools/logic-check/run.sh` — v1.0.7 **284 PASS / 0 FAIL** (방장·내보내기 38개 추가: 방장 찾기·레거시 방·내보낸 목록 합치기/한도/중복, 방 문서 hostDeviceId·kickedIds 배열 JSON·마스크)
- `bash tools/server-check/run.sh` — v1.0.7 실서버 **33/33 통과** (v1.0.6 의 20개 + 방장 13개: 레거시 방 멤버 쓰기 200, kickedIds·hostDeviceId 200, **내보낸 기기 멤버 쓰기 403**, 남은 기기 200, 내보낸 기기 메시지 403, kickedIds 21개·문자열 403, 방 없는 멤버 쓰기 200, 약속 PATCH 200)
- `bash tools/ui-smoke/run.sh` — v1.0.7 **25개 통과** (새 10개: 하단 탭 인셋·3버튼 바, 지도+아래 채팅창 배치/토글/말풍선, 방장 배지·내보내기 버튼·게스트 숨김·레거시 방장·내보내짐 즉시 퇴장)
- `python3 tools/map-js-check/check.py` — v1.0.7 **33개 통과** (배열 인자로 넘긴 멤버 핀 회귀 검사 7개 추가, v1.0.6 코드에서는 5개가 실패하는 것을 확인)
- `./gradlew --offline lintDebug assembleDebug` 통과 (lint error 0, v1.0.5)
- `./gradlew --offline lintDebug assembleDebug` 통과 (lint error 0, v1.0.6)
- `bash tools/logic-check/run.sh` — v1.0.6 **246 PASS / 0 FAIL** (방 채팅 47개 추가: 글 다듬기·문서 ID 순서·합치기·읽지 않음·시각·5필드)
- `bash tools/server-check/run.sh` — v1.0.6 실서버 **20/20 통과**: (v1.0.5 의 12개) + 채팅 메시지 5필드 200, 목록 200, 빈 글·501자·6필드·고치기·지우기·소문자 코드 403
- `bash tools/ui-smoke/run.sh` — v1.0.6 **14개 통과** (채팅 탭: 방 코드·빈 대화·입력창·보낸 말풍선)
- `bash tools/server-check/run.sh` — v1.0.5 실서버 **12개 검사 전부 통과**: 방 생성·조회, 약속 찍기/지우기(updateMask), **방이 없을 때 약속 PATCH 는 403(버그 재현)**, 멤버 8필드(speedKmh·staySince) 200, **9필드 403**, 방 없는 멤버 쓰기 200, 멤버 삭제 200, 방 문서 삭제 403
- JVM 로직 검사 **전부 통과** (`tools/logic-check/run.sh`, v1.0.3 에서 약속 마스크 검사 4개 추가): 방 코드 생성·정규화(전각 문자 포함), 모드별 종료 시각·남은 시간·만료, 하버사인 거리, 이동 판정, Firestore 필드·JSON 직렬화(이스케이프·숫자 표기), 문서 되읽기
- APK 확인(v1.0.3): `aapt2 dump badging` 으로 패키지 `com.youngsu.pinlink` / versionCode 4 / 1.0.3 / targetSdk 35 / `INTERNET` 권한 / 권한 9종, `foregroundServiceType=0x8(location)` 서비스, `assets/privacy.html`, 5개 언어 문자열, adaptive icon 포함
- Firestore REST 요청 모양 검증: 앱이 보내는 그대로의 본문을 실제 Firestore 엔드포인트로 보내 **400(깨진 JSON)과 달리 403(규칙 거부)** 응답을 확인 — 즉 본문은 파싱되고 보안 규칙에서만 막힌다
- **실서버 왕복(v1.0.3, `pinlink-live`)**: 방 만들기 → 방 조회 → 약속 찍기 → 약속 지우기 → 멤버 위치 업로드 → 멤버 목록 → 나가기 전부 HTTP 200. 규칙 거부도 확인(소문자 코드 403 · 범위 밖 좌표 403 · 방 문서 삭제 403 · code 없는 방 문서 403). 검증 스크립트 `tool-results/pinlink-live-test.sh`
- v1.0.4 국내/해외 판별 검사 36개 추가(`tools/logic-check/run.sh`): 대한민국 경계값(위도 33.0/38.9, 경도 124.5/132.0), 파리·도쿄·뉴욕·시드니, 여유폭(±0.6°), 전환 규칙(키 없음·실패·중심 없음 → CARTO)
- 네이버 지도 인증 검증(2026-11-26, 실제 키): `curl -sI` → HTTP 200 · JS 326KB 정상 수신. 런타임 인증 엔드포인트 `https://oapi.map.naver.com/v3/auth?ncpKeyId=…&url=https://youngsujoa1-cyber.github.io/pinlink/` → `{"result":{"apiQuota":"200000","apiKeyInfo":"apiKey:map/webApiGroup"}}`, 같은 키로 등록되지 않은 주소(`evil.example.com`)·가짜 키는 HTTP 401 `Authentication Failed` — 등록한 도메인에서만 통과하는 것을 확인
- 네이버 지도 JS 실제 동작(같은 키, 등록 도메인 페이지에서 SDK 로드): 지도 생성·중심/줌 조회 정상, `nrbe.pstatic.net/styles/basic/…png` 타일 요청 발생(`performance` 리소스로 확인) → 인증 통과 후 타일까지 내려오는 것 확인
- 지도 페이지 JS를 Duktape 로 스텁 렌더링해 26개 동작 검사 (`python3 tools/map-js-check/check.py`, `pip install dukpy`): 멤버 마커 생성·재사용·삭제, 이름표/첫 글자/색/투명도/선택 링, 내 위치 점, 약속 깃발, 이동(`moveTo`), 다크 클래스 on/off, 고정 핀 on/off, 따라가기 on/off, 중심 콜백
- `tools/ui-smoke/run.sh` 에 지도 제공자 배지 검사 추가 — 네이버 지도가 준비되지 않는 환경에서 9초 뒤 CARTO 로 넘어가고 앱은 살아 있는지(13개 테스트 전부 통과)
- **못 한 것**: 이 환경에는 기기·에뮬레이터가 없어 실제 화면 렌더링, GPS 측정, 백그라운드 서비스 유지, 광고 노출, **두 기기 사이의 실제 위치 동기화**, **네이버 지도 위에서의 핀·핀치 체감**은 설치 후 확인이 필요합니다(서버·인증·타일 요청은 위처럼 검증).

## v1.0.6 — 방 안 실시간 채팅 (2026-11-26)

**요청**: "방 안 사람들끼리 채팅할 수 있게도 할 수 있니?" → `v1.0.6` 으로 추가.

**서버(보안 규칙)** — `pinlink-live` Firestore 규칙을 콘솔에서 확장·게시(오늘 19:47, 성공)

- 새 컬렉션 `rooms/{code}/messages/{msgId}`: 읽기 공개 / **만들기만** 허용 / 고치기·지우기 금지(대화 통째 삭제 방지)
- 규칙이 강제하는 모양: 정확히 **5필드** `senderId`(1~64자)·`senderName`(≤40)·`senderColor`(≤9)·`text`(1~500자)·`createdAtMs`(0보다 큰 정수)
- 원본은 저장소의 `firestore.rules`(주석 포함) · 콘솔에 올리는 한 줄 본문은 `firestore.rules.oneline` (`python3 tools/rules-oneline.py` 로 생성/검증)

**메시지 저장 방식 — 왜 `runQuery` 를 안 쓰는가**

- Firestore REST 에는 `GET .../messages` 의 정렬 옵션이 없고, `POST ...:runQuery`(orderBy/where)는 **하위 컬렉션에서 403 PERMISSION_DENIED** 였습니다(같은 실행에서 `rooms` 루트 컬렉션은 200 — 규칙 문제가 아니라 이 프로젝트의 REST 경로 문제).
- 대신 문서 ID 를 **뒤집은 시각**(`b` + `MAX-ms` 19자 + `-무작위6자`)으로 만들어 **ID 오름차순 = 최신 순서**가 되게 했습니다. 그러면 `pageSize=1`(읽기 1회)로 새 메시지 유무를 확인하고, 새 게 있을 때만 최근 40건(읽기 40회)을 받아 옵니다.
- 실서버 확인: 같은 밀리초에 보내도 ID 가 겹치지 않고(500건), `pageSize=1` 이 항상 가장 최근 메시지를 돌려줍니다.

**앱**

- `core/PinLogic.kt`: `ChatMessage`·`cleanChatText`(앞뒤 공백·1~500자)·`chatDocId`/`chatMillisFromId`·`mergeChat`(ID 중복 제거+최근 N건)·`unreadCount`·`chatClock`·`chatDayLabel`
- `core/FirestoreCodec`: `chatFields`/`chatFrom`/`chatFieldPaths` — 5필드·`createdAtMs` 는 `integerValue`(초 단위 ISO 는 밀리초가 잘려 같은 초 메시지 순서가 깨짐)
- `data/PinCloud.kt`: `SyncEngine.sendMessage`/`messages` — CloudEngine(Firestore REST) + DemoEngine(메모리)
- `data/PinSession.kt`: 3초(채팅 열었을 때)·2초(닫았을 때는 20초) 폴링, 읽지 않음 수, 낙관적 전송(실패하면 거둠). 채팅 폴링은 **위치 공유와 별개** — 위치를 숨겨도 대화는 계속됩니다
- `ui/ChatScreen.kt` (신규): 유리판 헤더(방 코드·인원) · 날짜 구분선(오늘/어제/날짜) · 내 말풍선은 오른쪽 골드, 남의 것은 왼 쪽 유리판+아바타 · 400자부터 글자 수 · 500자 제한 · 빈 대화 안내 · 방이 없으면 만들기/참여 버튼
- 하단 탭 **`채팅`** 추가(+`BadgeDrawable` 읽지 않음) · 지도 우상단 채팅 버튼(배지) · 방 화면 `방 채팅` 카드(새 메시지 수)
- 5개 언어 문자열 13개씩 추가(ko/en/ja/zh/es), 아이콘 `ic_chat`·`ic_send`(호 명령 없는 단순 path — v1.0.1 크래시 재발 방지)
- `PinSession.init` 이 **Application 이 바뀌면 다시 초기화**하도록 수정(화면 검사 도구가 시험마다 새 Application 을 만들기 때문에 필요; 진짜 앱에서는 같은 컨텍스트라 한 번만 돕니다)
- 개인정보 처리방침(앱 내·`docs/privacy.html`)에 **방 채팅** 항목 추가(내용·닉네임·시각이 방 서버에 저장됨, 보낸 메시지는 수정·삭제 불가)

**검증**

- JVM **246 PASS** · 실서버 **20/20** · Robolectric **14개** · `lintDebug`·`assembleDebug` 통과
- APK `downloads/pinlink.apk` — `aapt2 dump badging` versionCode **7** / **1.0.6**, 12,753,723 B (sha256 `68a81b5c…`), debug 서명(`CN=Android Debug`), 5개 언어 `chat_title`(ko `방 채팅`, ja `ルームチャット`, zh `房间聊天`, es `Chat de la sala`), `ic_chat`·`ic_send` 포함

**남은 주의**

- **두 기기 사이 실제 채팅**은 설치 후 확인이 필요합니다(서버 왕복은 검증).
- 디자인 미리보기: `downloads/pinlink-chat-preview.png` (Robolectric 렌더 — 기기 캡처 아님, 상태바·광고는 안 보임)
- 검사용 대화가 `rooms/CHAT01/messages`·`rooms/CHKCHT/messages`·`rooms/CHKMSG/messages`·`rooms/UITEST/messages` 에 남습니다 — 규칙상 메시지는 지울 수 없어 **Firebase 콘솔에서만** 정리됩니다.
- 메시지는 방마다 계속 쌓입니다(최근 100건만 앱에 보이지만 서버에는 남음). 지울 수 없게 둔 대신, 문서가 많아지면 콘솔에서 오래된 방째로 정리하면 됩니다.
- 읽지 않음 배지는 앱이 켜져 있는 동안만 생깁니다(푸시 알림 없음). 알림이 필요하면 FCM 추가가 다음 단계입니다.

## v1.0.5 — "서버에 연결하지 못했어요" 원인과 수정 + 속도·체류·프리미엄 다크 (2026-11-26)

**실기기 증상**: 5G 로 연결된 폰에서 방 코드 `SV55WC` 를 띄운 채 지도 화면에 `서버에 연결하지 못했어요. 인터넷 연결을 확인해 주세요.` 토스트.

**원인 (실서버로 재현·확정)**

1. **그 방 문서가 서버에 없었습니다** — `GET rooms/SV55WC` → 404, `rooms` 컬렉션 0건. 화면의 코드·`공유 중` 은 기기에 저장된(prefs) 값이었습니다.
2. 지도 화면에서 이 문구가 뜨는 곳은 **약속 장소 저장**(`PATCH rooms/{code}?updateMask=…`) 한 곳뿐입니다. 문서가 없는 상태의 `PATCH` 는 Firestore 에서 **문서 만들기(create)** 로 처리되는데, 게시된 규칙의 create 조건 `request.resource.data.code == code` 를 약속 본문(`meeting*` 만)이 만족하지 못해 **403 PERMISSION_DENIED** (curl 로 그대로 재현).
3. 앱이 모든 비2xx·예외를 `false` 하나로 뭉개 `err_network` 만 띄웠습니다 — 권한 거부가 네트워크 문제로 보였던 이유.
4. 방이 없어도 **멤버 문서 쓰기는 200** 이라(하위 컬렉션은 부모 문서를 요구하지 않음) 지도·`공유 중` 은 정상으로 보였습니다.
5. `fetchRoom` 이 **404(없음)와 통신 실패를 구분하지 못해** 앱이 방이 사라진 걸 알아채지도, 고치지도 못했습니다.

**수정**

- `ensureRoom(seed)` — 방·약속을 쓰기 전에 `code`·`owner`·`createdAt` 이 들어간 온전한 문서를 보장. 앱 시작·폴링에서 방이 사라졌으면 **스스로 되살리고** 한 번 알립니다(`서버에 없던 방 정보를 다시 만들었어요`). 사용자의 `SV55WC` 도 다음 실행 때 서버에 다시 생깁니다.
- 실패를 이유별로 구분: `OFFLINE / DENIED(403) / MISSING(404) / BAD_REQUEST / SERVER / UNKNOWN` + Firestore 원문 메시지. 토스트에 사유 한 줄, `설정 → 동기화 진단` 에 마지막 오류·최근 통신 기록·`서버 다시 확인`·`기록 복사`.
- `SyncLog`: 최근 120줄을 기기에 남기고 복사할 수 있게(기기에서만 나는 문제를 캡처 없이 확인).
- **속도(km/h)**: GPS `location.speed` → km/h, 2km/h 미만은 정지(0). 속도를 못 받으면 두 측점 거리·시간으로 계산. 지도 상단 칩·멤버 카드·방 목록에 표시.
- **체류 시간**: 70m 안에서 서 있으면 `staySince` 유지, 움직이거나 벗어나면 새로 시작 → `12분째 머무름` / `1시간 25분째` / 1분 미만 `방금 도착`. Firestore `staySince` 로 동기화(재시작해도 이어짐).
- **프리미엄 다크**: 딥 옵시디언(`#080B12`~`#141B2D`) + 샴페인 골드(`#E5C158`/`#D4AF37`) + 플래티넘/시안. 지도 위 칩은 반투명 글라스 + 1dp 골드 헤어라인. 네이버 지도일 때 앱이 그리던 저작권 문구를 감춰 SDK 로고와 겹치지 않게 정리.
- **초대 문구에 Play 스토어 링크** 추가(5개 언어): `https://play.google.com/store/apps/details?id=com.youngsu.pinlink`
- 테스트 도구 `tools/server-check/run.sh` 추가, `tools/ui-smoke/run.sh` 의 Robolectric jar 내려받기 경로 오류 수정(파일 이름 `android-all-instrumented-…`).
- 버전 `versionCode 6` / `versionName "1.0.5"`

**검증**

- `tools/logic-check/run.sh` 199 PASS(속도 16·체류 12·문서 8필드 검사 추가) · `tools/ui-smoke/run.sh` 13개 통과 · `lintDebug` · `assembleDebug` 통과
- `tools/server-check/run.sh` 12/12 통과(위 목록)
- APK `downloads/pinlink.apk` — `aapt2 dump badging`: versionCode 6 / 1.0.5, debug 서명(다른 안드로이드 폰에 그대로 설치 가능)

**남은 주의**

- 실기기에서 GPS 속도·체류 값의 체감(터널·지하주차장 등)은 설치 후 확인이 필요합니다. 속도를 못 받는 기기에서는 위치 변화로 계산하므로 8초 업로드 주기만큼 늦게 반영됩니다.
- `tools/server-check/run.sh` 는 `rooms/CHECK5` 검사 방을 남깁니다(규칙상 앱에서 방 문서를 지울 수 없음). 콘솔에서 지우면 됩니다.

## v1.0.4 — 국내 네이버 지도 + 해외 CARTO (2026-11-26)

**한 일**

- 네이버 클라우드 플랫폼에 `PinLink` Application 등록 + Dynamic Map 키 발급(월 600만 건 무료). 등록한 Web 서비스 URL `https://youngsujoa1-cyber.github.io`, Android 패키지 `com.youngsu.pinlink`
- 키는 `local.properties` 의 `NAVER_MAP_CLIENT_ID` → `BuildConfig` 로만 들어갑니다(공개 저장소 0건). 지도 페이지(`assets/naver_map.html`)에는 `__NCP_KEY_ID__` 자리표시자만 있고, 앱이 실행할 때 채워 넣습니다
- `map/MapRegion.kt`: 대한민국 범위(33.0~38.9 / 124.5~132.0) 판별 + 전환 규칙(네이버 → CARTO 는 ±0.6° 여유를 두어 경계에서 깜빡이지 않음)
- `ui/widget/NaverMapView.kt`: `https://youngsujoa1-cyber.github.io/pinlink/` 를 baseURL 로 WebView 를 열어 네이버 지도 v3 를 그립니다(등록된 주소라서 인증 통과). JS 브리지로 중심 이동·핀 탭·길게 누르기·실패를 주고받고, 9초 안에 지도가 뜨지 않거나 인증·네트워크가 실패하면 CARTO 로 넘깁니다
- `ui/widget/HybridMapView.kt`: 두 지도를 하나의 API 로 감싸 지도 화면은 어느 쪽이 떠 있는지 몰라도 되게 했습니다. 지도 중심이 국내면 네이버, 해외로 나가면 CARTO(중심·줌 유지한 채)로 바뀌고, 우측 상단 `NAVER` / `CARTO` 배지와 저작권 표시(© NAVER Corp. / © OpenStreetMap · © CARTO)도 함께 바뀝니다
- 기존 기능을 네이버 지도 위에서도 동일하게: 밝은/어두운 지도(어두운 쪽은 지도만 CSS 색반전, 핀은 한 번 더 반전해 원래 색 유지), 내 위치 파란 점, 멤버 핀·이름표·선택 링·오래된 핀 흐리게, 약속 장소 깃발, 방 전체 팬/핀치/두 번 탭 확대, 내 위치로 이동, 정중앙 고정 핀으로 약속 찍기
- **길게 누르기**로 약속 장소 찍기 추가(두 지도 모두) — 누른 자리에 바로 이름 입력 창
- 버전 `versionCode 5` / `versionName "1.0.4"`

**검증**

- 네이버 지도 인증: `curl` HTTP 200 + 런타임 인증 엔드포인트 결과(위 "검증한 것" 참고), 등록되지 않은 도메인·가짜 키는 401
- `./gradlew --offline lintDebug assembleDebug` · `tools/logic-check/run.sh`(국내/해외 36개 추가) · `tools/ui-smoke/run.sh`(13개) 전부 통과
- APK `downloads/pinlink.apk` (11.2MB) · `aapt2 dump badging` versionCode 5 / 1.0.4

**남은 주의**

- 네이버 지도는 무료 쿼터(월 600만 건) 안에서만 무료입니다. 지도 1장을 열 때마다 타일·인증 호출이 쌓이므로 사용자가 늘면 콘솔에서 사용량을 확인하세요
- 네이버 지도 어두운 모드는 공식 다크 스타일이 아니라 CSS 색반전입니다(로고까지 반전됨). 네이버가 스타일맵(커스텀 스타일)을 제공하면 그쪽으로 바꾸는 편이 더 깔끔합니다

## v1.0.3 — 무료 Firebase 실서버 연결 (2026-11-26)

**한 일**

- 사용자 계정(youngsujoa1@gmail.com)으로 **PinLink 전용 무료 Spark 프로젝트 `pinlink-live`** 를 만들고 서울 리전(`asia-northeast3`)에 Cloud Firestore 생성 (Gemini 사용설정·개발자 프로그램·애널리틱스는 모두 해제, 결제수단 등록 없음)
- `rooms/{code}` + `rooms/{code}/members/{deviceId}` 규칙 게시 (읽기 공개 / 방 생성·수정은 6자리 코드·필드 크기 제한 / 방 삭제 불가 / 멤버 삭제 허용 / 나머지 전면 차단)
- `local.properties` 에 `FIREBASE_PROJECT_ID=pinlink-live`·`FIREBASE_API_KEY` 를 넣고, `build.gradle.kts` 의 기본 프로젝트 ID 도 `daeri-ledger-spots` → `pinlink-live` 로 교체 (APK dex 에 남은 `daeri-ledger-spots` 문자열 0건 확인)
- API 키를 Google Cloud 콘솔에서 **Cloud Firestore API 전용**으로 제한
- **버그 수정**: `setMeeting` 이 `updateMask` 없이 PATCH 해서 방 문서가 통째로 교체되던 문제 → `FirestoreCodec.meetingFieldPaths()`·`meetingMaskQuery()` 를 만들어 항상 마스크를 붙임(설정·삭제 모두). JVM 검사 4개 추가.
- 버전 `versionCode 4` / `versionName "1.0.3"`

**검증**

- 실서버 왕복·규칙 거부 전부 확인(`tool-results/pinlink-live-test.sh`) — 테스트 문서는 콘솔에서 삭제해 지금 `rooms` 컬렉션은 비어 있습니다
- `./gradlew --offline lintDebug assembleDebug` · `tools/logic-check/run.sh` · `tools/ui-smoke/run.sh` 통과
- APK `downloads/pinlink.apk` (11.2MB)

**남은 주의**

- 방 문서는 규칙상 삭제할 수 없어 오래된 방은 `rooms` 컬렉션에 계속 쌓입니다(문서 1건 ≈ 수백 바이트, Spark 저장 1GiB). 정리가 필요하면 콘솔에서 직접 지우거나, 나중에 TTL/Cloud Functions(Blaze 전환)로 자동화할 수 있습니다.
- 6자리 코드를 아는 사람은 누구나 방에 들어와 위치를 올릴 수 있는 구조입니다(앱 설계상 인증 없음). 스팸이 문제가 되면 Firebase App Check(Play Integrity) 도입이 다음 단계입니다.
- 나중에 Firebase Auth(익명 로그인 등)를 붙이면 API 키 제한에 Identity Toolkit API 를 다시 추가해야 합니다.

## v1.0.2 — 지도가 흐리고 지저분하던 문제 (2026-11-26)

**원인 (두 가지)**

1. `local.properties` 의 `CARTO_KEY` 가 비어 있어 256×256 OpenStreetMap 기본 타일로 떨어졌다 — OSM 기본 스타일은 도로·건물·POI 가 빽빽해 "지저분"하고, density 3 기기에서 256px 타일을 768px 로 3배 늘려 그려 "흐릿"했다.
2. `MapTileProvider` 가 `@2x`(512×512) 타일을 요청하지 않았고, CARTO 키 파라미터 이름도 틀렸다(`api_key` → CARTO 는 `key`). 틀린 이름으로 보내면 200 응답과 함께 **'API KEY REQUIRED' 워터마크 256×256 타일**이 온다.

**수정**

- `CARTO_KEY` 적용 + `https://{a|b|c|d}.basemaps.cartocdn.com/{style}/{z}/{x}/{y}@2x.png?key=…` 로 512×512 타일 요청(좌표로 서브도메인 분산)
- 스타일 2종: **다크(Dark Matter)** 기본 · **밝은 지도(Voyager)** — 지도 우측 상단 레이어 버튼으로 1탭 전환, `AppPrefs.mapStyle` 에 저장
- 디스크 캐시를 스타일별 `pinlink-tiles/v2_dark` / `v2_light` 로 분리하고, v1.0.1 의 저해상도 `v1` 캐시는 첫 실행 때 삭제
- 렌더링: 타일 Paint 에 `FILTER_BITMAP_FLAG`+`ANTI_ALIAS_FLAG`, 줌이 바뀌는 순간 **부모 타일(z-1) 크롭 확대 폴백**(빈 격자 깜빡임 제거), 화면 둘레 한 줄 프리페치, 다운로드 스레드 3→6, 메모리 캐시 예산 확대(512px 타일 ≈ 1MB/장)
- @2x 요청이 512px 미만(=워터마크)으로 오면 실패로 보고 OpenStreetMap 으로 폴백
- CARTO 무료 티어 조건인 지도 저작권 표시(`© OpenStreetMap contributors · © CARTO`)를 지도 위에 추가

**검증**

- `curl`/파이썬으로 zoom 3·12·15·17·18 의 dark_all·voyager `@2x` 타일이 **모두 HTTP 200 · 512×512** 로 내려오는 것 확인(키 파라미터 `key`)
- 앱과 같은 계산으로 타일을 이어 붙인 미리보기: `downloads/pinlink-map-dark-preview.png`, `pinlink-map-light-preview.png`, 비교용 `pinlink-map-v101-compare.png`
- `./gradlew --offline lintDebug assembleDebug` · `tools/logic-check/run.sh` · `tools/ui-smoke/run.sh` 통과, APK `versionCode 3 / versionName 1.0.2`
- **못 한 것**: 기기에서의 실제 체감(핀치 중 부드러움)은 설치 후 확인 필요. CARTO 키는 2026-11-30 이후 재등록이 필요할 수 있음(키 정책 FAQ).

## v1.0.1 — 설치 후 첫 실행 크래시 + 기본 아이콘 문제 (2026-11-26)

**원인 (한 가지)** — 벡터 드로어블 `pathData` 의 호(arc) 명령에 플래그를 붙여 쓴 표기

```
a2.5 2.5 0 010-5      ← 기기(ART)의 PathParser 가 "a needs to be followed by a multiple of 7 floats" 로 거부
```

- `ic_place`(지도 핀)가 `MapScreen` 을 만드는 순간 `setImageResource` 로 읽히면서 `Resources$NotFoundException` → **앱이 열리자마자 종료**
- 같은 표기를 쓰던 `ic_notification`(포그라운드 알림 아이콘), `ic_launcher_monochrome`(적응형 아이콘 레이어)도 같은 오류
- 적응형 아이콘은 레이어 하나만 실패해도 통째로 못 읽어서 런처가 **기본 안드로이드 아이콘**으로 떨어졌다

**수정**

- 세 드로어블의 경로를 호 명령을 쓰지 않는 구글 Material Icons 표준 `place` 경로로 교체 → APK 안에 붙여 쓴 플래그 표기가 0건
- 적응형 아이콘 앞면을 벡터가 아니라 그림(PNG, `mipmap-*dpi/ic_launcher_foreground`)으로 바꿔 3D 아이콘이 그대로 보이게 함 (같은 계열 앱들이 쓰는 방식)
- 시작 경로 보강: `MainActivity` 화면 만들기를 try/catch 로 감싸 실패하면 앱을 죽이는 대신 안내 화면([다시 열기])을 보여 준다. 배너 광고는 첫 화면 뒤에 붙인다
- AdMob 자동 초기화 provider(`MobileAdsInitProvider`)를 매니페스트에서 빼고 `PinLinkApp`→`AdManager` 가 try/catch 안에서 직접 초기화 (앱 코드 밖에서 시작 중 던지던 예외 차단, 앱 ID meta-data 는 그대로)
- `CrashLog`: 잡히지 않은 예외를 기기에 적어 두고 다음 실행 때 화면에 보여 준다 (복사 버튼) — 재현되지 않는 크래시를 사용자 캡처 한 장으로 확인하기 위한 장치

**검증 (Robolectric, 실제 안드로이드 파서 = `@GraphicsMode(NATIVE)`)**

- `ResourceSmokeTest`: 앱의 **모든 drawable·mipmap 을 실제 파서로 inflate** (12개 테스트 전부 통과), 런처 아이콘·알림 아이콘을 비트맵으로 그려 픽셀 확인
- `UiSmokeTest`: 앱 시작 → 첫 실행 언어 카드 → 탭 이동(지도/방/설정) → 방 만들기 다이얼로그 → 저장된 공유 상태 복원 → 크래시 기록/안내 창
- legacy 그래픽 모드에서는 이 오류가 그냥 넘어가므로, 테스트는 반드시 NATIVE 모드로 돌린다

## v1.0.7 — 방장 내보내기 + 지도 아래 채팅 + 실기기 버그 2건 (2026-11-27)

**요청**: 실기기 테스트 화면(방 탭 `3명이 공유 중`: 테스트방·Ddd·구형폰)과 함께
`"여기서 방장이내보내기기능있으면좋겠어"` · `"그리고 채팅창을 지도밑으로해줘"` +
같은 테스트에서 발견된 버그 2건(네이버 지도 멤버 핀 미표시, 3버튼 바 폰에서 하단 탭 사라짐).

### 1. 방장 내보내기 (서버 + 앱)

- **방장 식별**: 방을 만들 때 `rooms/{code}` 에 `hostDeviceId` 를 저장합니다. v1.0.6 까지 만든 옛 방(필드 없음)은 **그 방을 만든 기기만** 방장으로 보고, 그 기기가 앱을 열면 `hostDeviceId` 를 한 번 채워 넣습니다(`claimHost`, updateMask). 방장을 모르는 기기에서는 아무에게도 내보내기 버튼이 보이지 않습니다.
- **재입장 차단은 규칙이 합니다**: `rooms/{code}.kickedIds`(문자열 배열, 최대 20)에 들어간 기기는 `members/{deviceId}` 를 **만들 수도 고칠 수도 없습니다**(403). 그래서 내보내진 폰의 위치 공유 타이머(8초)가 그 사이에 자기 문서를 다시 써도 방에 재등장하지 않습니다. 같은 이유로 그 기기의 채팅 쓰기도 403 입니다.
  - 순서가 중요합니다: **① `kickedIds` PATCH → ② `members/{deviceId}` DELETE**. 반대로 하면 삭제와 다음 업로드 사이에 재등장합니다.
- **내보내진 폰의 동작**: 방 문서 폴링(공유 중 24초, 숨김 20초)에서 자기 ID 를 발견하면 즉시 포그라운드 서비스를 멈추고 내 멤버 문서를 지운 뒤 방에서 나가고, `"방장에 의해 방에서 나갔어요"` 안내 창을 한 번 보여 줍니다(`PinSession.onKickedOut` → `consumeKickedNotice`).
- **화면**: 멤버 행 닉네임 옆 `방장` 배지(내 행 포함), 방장에게만 **다른 멤버** 행에 `내보내기` 버튼, 누르면 `"{이름} 님을 방에서 내보낼까요?"` / `취소` / `내보내기` 확인 창.
- **레거시 규칙 안전성**: `kicked()` 함수는 `exists()` + `'kickedIds' in …` 가드로 옛 방(필드 없음)과 방 문서가 없는 경우에도 오류 없이 `false` 입니다 — 실서버에서 **200** 으로 확인했습니다(회귀 검사로 고정).
- **데모 모드**: 데모 방에서도 방장(이 기기)이 가상 친구 Mina·Alex 를 내보낼 수 있고, 내보낸 친구는 목록에서 사라집니다.

### 2. 지도 아래 채팅창

- `지도` 탭이 세로로 **지도 영역(weight 1) → 채팅 패널(화면의 33%, 178~300dp)** 로 나뉩니다.
- 패널: 헤더(제목·인원·안 읽음·`크게 보기`·`접기`), 최근 30건 말풍선(내 것은 골드·남의 것은 유리판+아바타), 입력줄·전송 버튼.
- 헤더를 누르면 접힙니다(헤더만 남아 지도가 넓어짐). 약속 장소를 고르는 동안에는 패널을 숨겨 지도를 넓게 씁니다.
- 펼쳐져 있는 동안에는 새 메시지를 **읽음**으로 쳐서 하단 탭·지도 버튼 배지와 같은 상태를 씁니다(`PinSession.setInlineChatOpen`/`markChatSeen`). 지도 탭을 떠나거나 앱이 배경으로 가면 자동으로 내려갑니다.
- 키보드가 올라오면 콘텐츠만 키보드 높이만큼 올립니다(edge-to-edge 에서 `adjustResize` 가 창을 줄여 주지 않기 때문).

### 3. 실기기 버그 수정

| 증상 | 원인 | 수정 |
| --- | --- | --- |
| 네이버 지도에 내 점만 보이고 다른 멤버 핀이 0개 | `NaverMapView.pushMembers` 는 `PinLink.setMembers([{…}])`(배열 리터럴)로 넘기는데 `naver_map.html` 의 `setMembers` 가 무조건 `JSON.parse(json)` → 배열이 `"[object Object]"` 가 되어 `SyntaxError` → `catch` 가 빈 배열로 덮음 | 배열이면(`Array.isArray`) 그대로 받고, 문자열일 때만 파싱. 지도 JS 검사에 **배열 인자 회귀 검사** 7개 추가(v1.0.6 HTML 에서 5개 실패 확인) |
| 3버튼 내비게이션 바 폰에서 하단 탭이 검은 빈칸 | `BottomNavigationView` 가 시스템 하단 인셋(약 48dp)을 자기 `paddingBottom` 에 더해 64dp 중 대부분이 패딩이 됨 | 탭 바에 자체 인셋 리스너를 달아 패딩을 0 으로 유지, 인셋은 최하단 배너(`adContainer`)에서만 먹음. Robolectric 검사로 인셋 144px 을 넣어도 `paddingBottom == 0`, 높이 64dp, 탭 4개 확인 |

## v1.0.8 — 채팅·위치 지정 반응 속도 (2026-11-27)

**요청**: `"내가글을쓰거나 위치지정같은거하먼 딜레이가너무돼는듯해"` → `v1.0.8`(versionCode 9).

### 1. 왜 늦었나

`PinSession` 의 타이머는 **5초 고정 틱**이었고, 각 폴링은 "주기가 지났는가"를 그 틱에서만 확인했습니다.
그래서 선언된 주기와 실제 주기가 달랐습니다.

| 대상 | 선언된 주기 (v1.0.7) | 실제 동작 | v1.0.8 (화면 켜짐) |
| --- | --- | --- | --- |
| 채팅 확인 | 3초 | **5초** | **1.5초** (접어 두면 5초) |
| 멤버 위치 받기 | 8초 | **10초** | **3초** |
| 내 위치 올리기 | 8초 | **10초** | **3초** |
| 방 문서(약속 장소·내보내기) | 8초 × 3회 = 24초 | **최대 30초** | **3초** |
| 타이머 틱 | 5초 | 5초 | **1초** |

화면이 꺼져 있을 때는 배터리를 아끼도록 기존 값(5초 틱 · 채팅 20초 · 위치 8초 · 방 24초)을 그대로 둡니다.

### 2. 바꾼 것

- `core/PinLogic.kt`: `PollTiming`(틱·채팅·멤버·방 문서·업로드 주기) + `timing(uiVisible, chatVisible)` + `isDue(lastAt, now, everyMs)`.
  안드로이드 없이 계산되므로 JVM 검사(`tools/logic-check`)로 값을 고정했습니다.
- `data/PinSession.kt`:
  - 틱은 `timing.tickMs`(1초/5초)로 다시 예약하고, 각 폴링은 자기 주기를 넘겼을 때만 나갑니다(`ROOM_POLL_EVERY` 같은 배수 방식 제거).
  - **화면 복귀 즉시 1회**: `setUiVisible(true)` → `kickClock()` 이 마지막 시각을 0으로 내리고 타이머를 다시 걸어, 5초를 기다리지 않고 바로 방 문서·멤버·채팅을 한 번 확인합니다.
  - 지도 아래 채팅창을 펼치면(`setInlineChatOpen(true)`) 다음 틱에서 바로 채팅을 받아 옵니다.
  - **약속 장소 낙관적 반영**: `setMeeting` 이 호출 즉시 `meeting = point` + `notifyChanged()` 를 하고, 서버 요청이 **실패했을 때만** 이전 값으로 되돌립니다. 저장 중(`meetingSaving`)에는 방 문서 폴링이 옛 값을 들고 와도 깃발이 깜빡이지 않습니다(`PinLogic.meetingAfterRefresh`). 늦게 도착한 옛 응답이 최신 값을 덮지 않도록 요청 순번도 비교합니다.
  - 채팅 전송이 실패해 낙관적으로 넣은 메시지를 거두면 `topChatId` 도 다시 잡습니다 — 서버에는 실제로 들어갔을 수 있으므로 다음 폴링에서 되살아납니다.
- `ui/MapScreen.kt`: 약속 장소 저장을 `saveMeeting()` 하나로 모으고, 픽 모드를 닫은 뒤 이름을 정하면 **서버 응답을 기다리지 않고 바로** `refresh()` 로 깃발을 그립니다.
- `ui/MainActivity.kt`: `refreshSoon()` 의 지연을 60ms → **16ms(한 프레임)** 로 줄였습니다(여러 번 바뀐 상태는 그대로 한 번에 그립니다).
- `data/PinCloud.kt`: 통신 스레드 3 → **6**(폴링이 3초·1.5초로 늘어 느린 요청이 뒤를 줄 세우지 않게), 타임아웃 연결 6초·응답 8초(v1.0.7 은 각 10초), 그리고 **이번 실행에서 존재를 확인한 방은 `ensureRoom` 의 읽기 왕복을 건너뜁니다** — 약속 장소 저장이 왕복 2회 → 1회가 됩니다(방이 사라졌으면 다음 폴링이 알아채고 403 이면 다시 확인합니다).
- 채팅 화면(`MapChatPanel`·`ChatScreen`)은 이미 낙관적 전송 + 서명 비교로 **바뀐 내용일 때만** 다시 그립니다(60ms 디바운스 없음). 이번 버전에서는 확인만 하고 구조는 그대로 두었습니다.

### 3. 비용 메모

화면이 켜져 있는 동안 폴링이 빨라진 만큼 Firestore 무료 한도(Spark: 하루 읽기 5만·쓰기 2만)를 더 씁니다.
3초 주기로 위치를 올리면 한 시간에 약 1,200회 쓰기이고, 폴링 읽기는 방 인원수만큼 늘어납니다.
짧게 쓰는 용도에는 충분하지만, 하루 종일 켜 두는 사용이 많아지면 주기를 5~8초로 늘리거나 유료(Blaze) 전환이 필요합니다.

**검증**: JVM **313 PASS** · 실서버 **33/33** · Robolectric **28개** · 지도 JS **33개** · `lintDebug`(error 0)·`assembleDebug` 통과.
APK `downloads/pinlink.apk` — `aapt2 dump badging` versionCode **9** / **1.0.8**, 11,358,814 B (sha256 `0d64e7c6…`), debug 서명.

## v1.0.9 — 서버 사용량 절약 (2026-11-27)

**배경**: v1.0.8 에서 반응 속도를 1.5~3초로 당긴 뒤 여러 대의 폰을 켜 두자, `pinlink-live` 가 2026-11-27 15:32 경
`429 RESOURCE_EXHAUSTED`(하루 읽기 5만 회 한도)에 도달했습니다. 화면에서 보이는 반응은 그대로 두고 **가만히 있을 때와 화면이 꺼진 상태의 낭비 요청**만 줄였습니다(`v1.0.9`, versionCode 10).

### 1. 어디서 얼마나 나갔나 (2명이 있는 방, 1시간 기준)

| 상태 | v1.0.8 | v1.0.9 | 줄어든 양 |
| --- | --- | --- | --- |
| 화면 켜짐 · 읽기 | 채팅 1.5초(2,400) + 멤버 3초×2명(2,400) + 방 3초(1,200) = **6,000** | 채팅 2.5초(1,440) + 멤버 6초×2명(1,200) + 방 6초(600) = **3,240** | **46%** |
| 화면 켜짐 · 내 위치 쓰기 | 3초마다 덮어쓰기 = **1,200** | 가만히 있으면 **120** (5m 움직이거나 30초마다) | **90%** |
| 화면 꺼짐 · 읽기 | 채팅 20초(180) + 멤버 8초×2명(900) + 방 24초(150) = **1,230** | 채팅 60초(60) + 멤버 60초×2명(120) + 방 30초(120) = **300** | **76%** |
| 화면 꺼짐 · 쓰기 | 8초마다 = **450** | 45초마다 = **80** (15m 움직이거나 45초마다) | **82%** |

하루 **4시간 켜 두고 20시간 꺼 두는** 사용(2명 방, 기기 1대)으로 계산하면 —

| 하루 사용량 | v1.0.8 | v1.0.9 | 무료 한도(5만 읽기·2만 쓰기) 대비 |
| --- | --- | --- | --- |
| 읽기 | **48,600** (한 대로 하루 한도 소진) | **18,960** | 38% — 같은 한도로 **약 2.6배** 오래 |
| 쓰기 | **13,800** | **2,080** | 10% — **약 6.6배** 여유 |

이동 중에는 5m 마다(화면 꺼짐 15m) 올리므로 걷거나 운전하는 동안에는 쓰기가 다시 늘어납니다. 대신 **차를 세워 두고 기다리는 시간**이 긴 사용(대리운전·약속 대기)에서 쓰기가 크게 줄어듭니다.

### 2. 바꾼 것

- `core/PinLogic.kt`
  - `PollTiming` 에 `uploadMeters`(이만큼 움직이면 올린다) 추가, 값은 화면 켜짐 **채팅 2.5초 / 접힘 8초 / 멤버·방 문서 6초 / 업로드 5m·30초**, 꺼짐 **틱 10초 / 채팅·멤버 60초 / 방 30초 / 업로드 15m·45초**.
  - `shouldUpload(lastUploadAt, lastLat, lastLng, uploadedBefore, fix, now, meters, gapMs)` — 처음 올리기·이동·경과·시계 역행만 참. 같은 좌표를 매 주기 덮어쓰지 않습니다.
  - 429 대응: `quotaCooldownMs`(처음 30초, 10분 안에 또 걸리면 60초), `inQuotaCooldown`, `quotaRemainingMs`, `quotaNoticeDue`(안내는 10분에 한 번).
- `data/PinSession.kt`
  - 마지막으로 **서버에 올린 좌표**를 기억하고, GPS 측정이 올 때마다 `shouldUpload` 로 판단합니다(수동 전송 — 공유 시작·일시정지·방 입장 — 은 그대로 즉시).
  - **429 쿨다운 중에는 폴링 자체를 멈춥니다**(화면만 갱신). 쿨다운·안내 시각은 `noteFault` 에서 한 번만 기록합니다.
  - 화면 복귀(`kickClock`)는 그대로 **즉시 1회** 확인합니다 — 앱으로 돌아오면 약속 장소·새 메시지가 바로 보입니다.
- `data/PinCloud.kt` — 429 를 받으면 세션에 **30~60초 쿨다운**을 걸고, 그동안 요청은 서버로 나가지 않고 같은 429 로 돌려줍니다(로그는 첫 1건만).
- `ui/MainActivity.kt` — 429 는 "서버 고장"이 아니라 **"서버 일일 무료 사용량이 찼어요 (429)"** 로 안내하고, 한도 안내 토스트는 10분에 한 번만 띄웁니다(5개 언어 추가: `toast_quota`·`fault_quota`).
- `tools/ui-smoke/run.sh` — 힙 크기를 `GRADLE_HEAP`·`TEST_HEAP` 로 조절할 수 있게 하고(기본값은 그대로 2048m), 작업 사본을 만들 때 `app/build` 를 복사하지 않습니다(메모리·시간이 빠듯한 환경용).

### 3. 검증

- JVM **349 PASS** (위치 업로드 조건 15개·429 쿨다운 14개·폴링 주기 35개) · 지도 JS **33개** · Robolectric **28개** · `lintDebug`(error 0) · `assembleDebug` · `bundleRelease` 통과.
- 실서버 검사 **33/33**(19:41 — 한도 초기화 뒤). 한도가 소진돼 있던 16:2x 에는 읽기 3건이 `429` 로 막혀 30/33 이었습니다(이번 버전의 출발점).
- APK `downloads/pinlink.apk` — versionCode **10** / **1.0.9**, 11,285,789 B (sha256 `e78ce2ad…`), debug 서명. AAB `downloads/pinlink-release.aab` — 6,472,021 B (sha256 `21ccc524…`), Play 업로드 키(`topster-upload.jks`, CN=Topster, SHA-256 `48:CE:06:87…`) 서명 · 실제 AdMob ID 3개(앱 ID·배너·전면)만 포함하고 테스트 ID 0건.

## v1.1.0 — 여러 방 · RTDB · 무전 · 핀 상시 속도 · 12개 언어 (2026-11-29)

**요청**: 2026-11-27 `"방여려개들어갈수있게해줘"` · `"잊어버리지만않으면돼ㅎ"`, 같은 날 라이더용 인터넷 무전(`ㅇㅋ1번으로하자`),
2026-11-29 `"핀클릭안해도 속도가 항상 보이게"`(지도 핀 아래 이름표), 그리고 12개 언어 원형 국기 온보딩.
서버는 Firestore 하루 무료 한도(읽기 5만·쓰기 2만, `429 RESOURCE_EXHAUSTED`)를 없애려고 **Realtime Database** 로 옮겼습니다.

### 1. 여러 방 (최대 5개)

| 항목 | 내용 |
| --- | --- |
| 방 목록 | `core/Rooms.kt` 의 `RoomLedger` — 코드·방장·만든 시각·공유 모드·종료 시각·마지막으로 연 시각. `AppPrefs.roomsRaw` 에 JSON 으로 저장하고, v1.0.11 이전 사용자의 방 하나는 그대로 목록의 첫 방으로 옮깁니다 |
| 전환 | 지도·방·채팅 화면 상단 칩(`RoomSwitcher`). `+` 는 방 추가(만들기/코드로 참여). 활성 방을 바꾸면 그 방의 멤버·채팅·약속·무전만 보입니다 |
| 방마다 따로 | 공유 모드(계속/1·3·8·24시간/일시정지)·시작 시각·종료 시각·방장·내보낸 목록·안 읽은 채팅·무전을 `runtimes[code]` 로 분리 |
| 나가기 | 보던 방을 나가면 다음 방으로, 다른 방을 나가면 보던 방 유지. 공유 중인 방이 하나도 없을 때만 포그라운드 서비스를 멈춥니다 |
| 상한 | `RoomLedger.MAX_ROOMS = 5` — 넘으면 가장 오래전에 연 방을 버립니다(안내 문구 `rooms_full`) |

### 2. Firebase Realtime Database (`pinlink-live`)

- 구조: `rooms/{code}` · `rooms/{code}/members/{deviceId}`(9키: name·color·lat·lng·battery·sharing·speedKmh·staySince·at) · `rooms/{code}/messages/{key}` · `rooms/{code}/radio/{key}` · 약속은 `rooms/{code}/meeting`
- 통신: `data/RtdbEngine.kt` — REST(`.json`, PATCH/PUT/GET/DELETE). 채팅·무전은 `orderBy="$key"&limitToLast=N` 으로 최근 것만 읽고, 키는 `PinLogic.chatDocId`(뒤집은 시각)라 **오름차순 = 최신 순서**입니다
- 폴백: RTDB 가 404·권한으로 막히면 `Sync.switchToFirestore()` 로 이번 실행에서 Firestore REST 로 갑니다(그때 무전은 `radio-rtdb-only` 안내)
- 보안 규칙: 뿌리(`/.json`)는 **401** 로 닫고 `rooms/{code}` 아래만 읽기/쓰기 허용 — 방 코드를 아는 사람만 그 방을 봅니다
- 무료 한도: Spark 월 10GB 전송. Firestore 하루 한도와 달리 여러 대를 켜 둬도 하루 만에 막히지 않습니다

### 3. 인터넷 무전 (PTT)

- `data/Radio.kt` — `MediaRecorder`(MPEG_4/AAC, 22.05kHz·24kbps 모노, 최대 15초) → base64(최대 64만 자) → RTDB. 블루투스가 붙어 있으면 `startBluetoothSco` 로 재생, 끝나면 스피커폰 상태·SCO 를 원래대로 되돌립니다
- `ui/PttButton.kt` — 지도 오른쪽 아래 마이크 버튼. 누르는 동안만 녹음하고 `Hold to talk` 안내, **0.35초 미만**·15초 초과는 보내지 않습니다
- 자동 재생: 내 것이 아니고 아직 안 들은 최근 10분 안의 무전만, 한 번에 하나씩(`RadioCodec.playable`). 서버에는 최근 12개만 남기고 오래된 키를 지웁니다
- 권한: `RECORD_AUDIO`·`MODIFY_AUDIO_SETTINGS`·`BLUETOOTH_CONNECT`, `uses-feature microphone required=false`

### 4. 핀 아래 상시 속도

| 지도 | 구현 |
| --- | --- |
| 네이버(WebView) | `naver_map.html` 의 `labelHtml`/`speedHtml` — 점 아래 이름표에 `이름 · <span class="spd">42 km/h</span>`, 정지는 `<span class="idle">정지</span>`. 라벨만 바뀌면 `textContent` 를 갱신해 **핀을 다시 그리지 않습니다**(잔상 방지) |
| CARTO(Canvas) | `ui/widget/MemberMapView.kt` — 핀 라벨을 `PinLogic.pinLabel(name, speedKmh, stopped)` 로 만들어 이름·속도를 함께 그립니다 |
| 공통 | `PinLogic.pinSpeedText`(42.4 → `42 km/h`, 0 → 정지 문구, 300 초과 → 300) · `PinLogic.pinLabel`(긴 이름은 10자에서 `…`) |

### 5. 12개 언어 + 원형 국기

- `res/values-{ko,en,ja,zh,es,pt,fr,de,id,vi,hi,ar}/strings.xml` + `xml/locales_config.xml` 12개 동기화
- `ui/LanguagePicker.kt`(설정에서 다시 고르기)·`ui/LanguageOnboarding.kt`(첫 실행 카드): 원형 국기 drawable 13개(기기 언어 포함), 선택 시 앱을 다시 만들지 않고 미리보기 갱신, 아랍어는 RTL 배치
- 7개 언어는 핵심 문구만 번역했습니다 — 그 항목만 `lint.xml` 에서 `MissingTranslation` 을 정보로 낮췄습니다

### 6. 검증 (v1.1.0, 2026-11-29 04:3x)

- `bash tools/logic-check/run.sh` — **488 PASS / 0 FAIL** (여러 방 21개: 상한·중복·전환·나가기·방마다 모드·저장/복원 / RTDB 26개: 경로·본문·이스케이프 / 무전 10개: 길이·자동 재생·정리 / 핀 속도표 9개)
- `bash tools/rtdb-check/run.sh` — 실서버 **26/26 통과** (뿌리 401, 방 만들기·읽기, 약속 넣기·지우기(null), 멤버 9키, 채팅 `orderBy`, 무전 base64, 나가기·방 정리)
- `python3 tools/map-js-check/check.py` — **48개 통과** · `bash tools/ui-smoke/run.sh` — **35개 통과** (여러 방 칩·무전 버튼·12개 국기 카드 미리보기 2개 포함)
- `./gradlew lintDebug` — **error 0 · warning 21** · `assembleDebug` · `bundleRelease` 통과
- APK `downloads/pinlink.apk` — versionCode **13** / **1.1.0**, 11,603,950 B (sha256 `2cb8ed33…`), debug 서명. AAB `downloads/pinlink-release.aab` — 6,618,444 B (sha256 `a562bca5…`), Play 업로드 키(`topster-upload.jks`, CN=Topster, SHA-256 `48:CE:06:87…`) 서명 · AdMob **실제 ID 3개만**(앱 ID `…~3545667688`, 배너 `…/2875196806`, 전면 `…/1562115134`), 테스트 ID 0건
- 미리보기: `downloads/pinlink-v110-map.png`(방 칩·무전 버튼), `pinlink-v110-rooms.png`(여러 방 목록), `pinlink-v110-language.png`(12개 국기), `pinlink-v110-settings.png`(무전 설정)

### 7. 못 한 것 / 남은 것

- Robolectric 은 WebView 지도를 그리지 않아 **핀 위 이름표의 실제 모양**은 미리보기 PNG 에 안 나옵니다 — JS 검사가 `42 km/h` 라벨 HTML 을 확인하고, 실기기 확인이 필요합니다
- 블루투스 헬멧·이어폰에서의 SCO 재생과 무전 음질은 실기기에서만 확인할 수 있습니다
- Play 콘솔 업로드는 사용자가 `pinlink-release.aab` 로 진행합니다

## v1.0.11 — 정밀 융합 위치 · 기지국 튐 방지 (2026-11-28)

**현상**(2026-11-28 03:23, 실서버 `rooms/AFZZE7` 확인): 두 기기(`이영수`, `홍`)가 의정부 금오동 **같은 자리**에 있었는데
카카오맵에서는 붙어 나오고 PinLink 서버에는 `이영수`(37.752287, 127.069945) · `홍`(37.750393, 127.060652) — **843.7m** 떨어져 올라왔습니다.

### 1. 원인

v1.0.10 은 `LocationManager` 의 융합(안드로이드 12+) · GPS · 기지국(`NETWORK_PROVIDER`)을 각각 걸었습니다.
문제는 **안드로이드 기본 `fused` 는 API 31+ 에서만 있고, GPS 가 약해지면(실내·차 안·구형 폰) 기지국 삼각측량이 그대로 통과**한 것입니다.
기지국 값은 오차가 수백m~1km 라서 카카오맵(Play Services 융합 = Wi-Fi + GPS + 기지국)과 800m 넘게 벌어졌습니다.

### 2. 고친 것

| 단계 | v1.0.10 | v1.0.11 |
| --- | --- | --- |
| 위치 경로 | 시스템 `LocationManager` 만 | **Play Services `FusedLocationProviderClient`**(`PRIORITY_HIGH_ACCURACY`, 2.5초 · 최소 이동 0m) 1순위 + 기기 위치는 보조. Play Services 가 없으면 기존 경로로 자동 폴백(`gms:<code>` 를 로그·진단에 남김) |
| 단발 요청 | `LocationManager.getCurrentLocation`(제공자) | 융합이 걸려 있으면 **`FusedLocationProviderClient.getCurrentLocation(PRIORITY_HIGH_ACCURACY)`** — `◉`·화면 복귀·공유 시작·워치독이 모두 이 경로 |
| 기지국 튐 | 정확도와 무관하게 더 새 값이면 채택 | **`PinLogic.fixVerdict`** — 기지국 대략 위치(>150m 또는 정확도 모름)는 **최근 2분 안에 정밀 위치(≤50m)가 있었으면 — 또는 지금 값이 기지국보다 나은 값(≤150m, Wi-Fi 융합의 ±60m 등)인데 2분 안이면 — 버림**. 2분 넘게 좋은 위치가 없었으면 받아들임(핀 고정 방지) |
| 첫 위치 | 그대로 채택 | 위치가 없을 때만 대략 위치를 임시 핀으로 쓰고 **`±840m` 정확도를 `SyncLog`·설정 진단에 남김** |
| 마지막 위치 | 제공자별 중 **가장 새것** | **정밀한 것 우선**, 그 안에서 가장 새것(`PinLogic.pickLastKnown`) |
| 진단 | 마지막 측정 제공자·정확도 | + **`fused` 상태(`on`/`gms:2`/`fail:…`)·등록 제공자에 `fused(gms)`·버린 기지국 측정 횟수/정확도**(복사용 진단에 `coarse` 줄) |
| 의존성 | `play-services-ads` 23.5.0 | + `com.google.android.gms:play-services-location` **21.0.1** (21.4.0 은 Kotlin 2.3 메타데이터라 Kotlin 2.0.21 프로젝트에서 컴파일 불가 — `incompatible version of Kotlin` 오류로 확인) |

### 3. 검증 (v1.0.11, 2026-11-28 05:27)

- `bash tools/logic-check/run.sh` — **422 PASS / 0 FAIL** (v1.0.10 394 + 정확도 필터 28개: 150m 경계·첫 위치 예외·2분 경계(119초/120초/121초)·정확도 모름·늦은 측정·마지막 위치 선택·`±840m` 표기)
- `bash tools/ui-smoke/run.sh` — **33개 통과** (`MapFollowTest` 5개 — 새 검사 `coarseCellFixDoesNotDragPinAway`: GPS ±8m 뒤에 들어온 기지국 ±840m 를 **무시**하고 무시한 사실을 진단에 남김)
- `python3 tools/map-js-check/check.py` — **42개 통과**
- `bash tools/server-check/run.sh` — 실서버 **33/33 통과**
- `./gradlew lintDebug` — **error 0 · warning 55** (모두 경고뿐: 더 새 라이브러리 알림·API 레벨 안내·미사용 리소스) · `assembleDebug` · `bundleRelease` 통과
- `bash tools/ui-smoke/run.sh` 는 실서버에 붙어 도는 검사라 `InstantMeetingTest` 한 건이 네트워크 타이밍에 따라 한 번 실패했다(같은 코드로 다시 돌리면 33/33). 이번 변경과는 무관한 기존 검사의 흔들림이다
- APK `downloads/pinlink.apk` — `aapt2 dump badging` versionCode **12** / **1.0.11**, 11,459,438 B (sha256 `e0af5d84…`), debug 서명(`CN=Android Debug`, `apksigner verify` 통과). AAB `downloads/pinlink-release.aab` — 6,532,459 B (sha256 `b4f59684…`), Play 업로드 키(`CN=Topster, O=Topster, C=KR`) 서명 · AdMob **실제 ID 3개만**(앱 ID·배너·전면) 포함, 테스트 ID 0건

### 4. 남은 것

- 실기기 두 대에서 같은 자리에 모았을 때 핀이 겹쳐 나오는지 확인(서버 `rooms/AFZZE7/members` 좌표 차이 150m 이내인지).
- Play 콘솔 업로드는 사용자가 `pinlink-release.aab` 로 진행(내부 테스트 트랙).

## v1.0.10 — 상대방 핀 선명화 · 위치가 저절로 따라오게 (2026-11-27)

**제보**(2026-11-27 저녁, 실기기 화면과 함께): "안 움직여" · "Gps못잡는듯" · "나도 새로고침눌러서 위치바꼈고" · "홍도안움직임",
그리고 지도 화면 스크린샷에서 ① `홍` 핀이 연분홍 반투명으로 거의 보이지 않음 ② 같은 `홍` 핀이 아래에 **까만 원**으로 한 번 더 겹쳐 있음
③ 우상단 채팅 버튼과 `NAVER` 배지가 붙어 있음 ④ 방 탭에서 오른쪽 `2분째`·`내보내기` 가 왼쪽 상태 문구(`배터리 59%`)와 겹쳐 보임.

### 1. 핀이 안 움직이던 원인과 고친 것

| 단계 | v1.0.9 (문제) | v1.0.10 |
| --- | --- | --- |
| 위치 요청 | `GPS` **한 제공자만** 선택해 등록. `GPS` 가 켜져 있는데 측정이 안 오면(실내·차 안·터널) 콜백이 끊긴 채 **재시도 없음** | **융합(`fused`, 안드로이드 12+)·`GPS`·`네트워크`를 각각 따로** 등록(하나가 실패해도 나머지는 삼), 최소 간격 2초·거리 조건 없음 |
| 등록 실패 | `listener` 만 잡아 두고 요청이 실패해도 그대로 → **그 프로세스에서는 영영 다시 요청 못 함** | 실패한 제공자만 기록하고, 걸린 것이 없으면 즉시 단발 요청 + 15초 워치독이 계속 재시도 |
| 멈춘 뒤 | 아무도 확인하지 않음 | **20초 넘게 측정이 없으면 15초마다** `getCurrentLocation` 으로 한 번 강제 측정(안드로이드 11 미만은 단발 요청) |
| 늦은 측정 | 도착 순서대로 덮어씀(핀이 뒤로 튐) | `PinLogic.betterFix` — **더 새 측정**만 채택, 같은 순간이면 **정확도가 좋은 쪽**. 1초 이상 오래된 값은 버림 |
| 화면 반영 | 측정이 와도 서버 업로드가 성공해야 화면이 갱신(429·오프라인에서는 파란 점이 멈춘 것처럼 보임) | 측정이 올 때마다 `notifyChanged()` — **서버와 무관하게** 파란 점·핀이 바로 따라옴 |
| 서버 업로드 | 실패해도 '올린 좌표'로 기억 → 그 뒤 5m 를 움직여도 다시 안 올림 | **성공한 좌표만** 기억, 실패하면 5초 뒤 재시도 |
| 수동 갱신 | `◉` 버튼은 지도 중심만 옮김(위치를 다시 받지 않음) | `◉`·설정 버튼이 **새 측정 → 서버 업로드 → 남의 위치 새로 받기**(`PinSession.refreshNow()`) |

### 2. 핀 잔상(까만 원) 정리

`naver_map.html` 은 멤버 목록이 올 때마다 `marker.setIcon()` 으로 HTML 아이콘을 **새로 만들었습니다**.
네이버 지도가 그때 옛 요소를 지우지 못해 같은 핀이 두 겹으로 남았고, 스크린샷의 `홍` 아래 까만 원이 그것입니다.
이제는 **좌표만 `setPosition` 으로 옮기고** 색·선택·오래됨은 DOM 클래스로 바꾸며, 목록에 없는 `[data-pin-id]` 요소는 지도에서 지웁니다(잔상 청소).

### 3. UI 정리

- 지도 우상단: 왼쪽 칩 묶음(공유 중·코드·속도)이 남는 자리를 쓰고, 오른쪽 `채팅 · NAVER · 지도 스타일` 세 버튼은 **8dp 간격**으로 떨어뜨렸습니다(좁은 화면에서도 버튼이 밀려 잘리지 않게).
- 방 탭 멤버 행: 상태 문구는 최대 2줄 + 말줄임, 오른쪽 상태에는 왼쪽 여백 10dp. 오른쪽 글자가 행을 만들 때 값(`2분째`)에 **멈춰 있어** 왼쪽(`2시간 11분째 머무름`)과 다른 말을 하던 것도 함께 고쳤습니다(이제 `정지`/`이동 중`, 문구 중복 제거).

### 4. 검증 (v1.0.10, 2026-11-27 22:36)

- JVM **394 PASS** (위치 수신 18개 — 살아 있음/재시도 간격/늦은 측정 거르기, 핀 색 28개) · 지도 JS **42개**(핀 이동·아이콘 재생성 금지·stale 클래스 포함) · Robolectric **32개**(`MapFollowTest` 4개: 새 측정이 지도까지 도달·옛 측정 무시·멤버 이동 시 JSON 갱신·갱신 후 상태 일치) · `lintDebug` error 0 / warning 52 · `assembleDebug` · `bundleRelease` 통과.
- 실서버 검사 **33/33** (22:34). 검사 방 `rooms/CHECK5`·채팅 `rooms/CHAT01/messages` 는 규칙상 앱에서 지울 수 없어 남습니다.
- APK `downloads/pinlink.apk` — versionCode **11** / **1.0.10**, 11,387,560 B (sha256 `07f1a6d5…`), debug 서명.
  AAB `downloads/pinlink-release.aab` — 6,479,590 B (sha256 `a3181e0a…`), Play 업로드 키(`CN=Topster, O=Topster, C=KR`) 서명.
