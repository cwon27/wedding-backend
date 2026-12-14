---
type: Log
---

# Log

<!-- 최신 날짜가 위. 한 줄에 무엇을, 어느 문서에, 근거가 무엇인지. -->

## 2026-12-14

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 10장 — GitHub Actions CI (push·PR 마다 `./gradlew test`). 근거: 테스트를 손으로만 돌리던 것, 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 9·12·13장 — 운영 저장소가 아직 local 이라던 옛 문장을 R2 사용 중으로 바로잡음. 근거: 운영 버킷에 실제로 걷는 시트를 올린 것, 사용자 지적.

## 2026-12-11

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·10장 — 이름·메시지의 비속어를 하트로 바꿔 저장 (`ProfanityFilter`). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8장 — `UpperBodyLock` 자리 찾기를 두 단계로 (결과 같고 더 빠름). 근거: 걷는 시트가 오래 걸린다는 사용자 의견.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 자동 검사에 다리 모양(`LEG_POSE`) 추가, 표시만. 근거: 운영 하객 1명이 절뚝이게 그려짐, 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후보를 1장으로 고정, `CANDIDATE_COUNT` 설정과 2장 고르기 제거. 근거: 사용자 결정.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — `UpperBodyLock`: 정지 칸의 손과 겹치는 것만 손으로 보기. 근거: 운영 하객 1명의 베이지 바지 허벅지가 지워짐.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후보 수를 설정 `CANDIDATE_COUNT`(기본 1)로. 근거: 사용자가 2장 고르기는 로컬에서 더 시험하고 걷기 변경만 먼저 배포하기로 함.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — `UpperBodyLock`: 윗옷 밑단까지 정지 칸으로, 손 옆 틈 메우기, 평균 색으로 다른 옷 가리기. 근거: 운영 하객 11명의 실제 걷기 그림.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후보 1장 → 2장, 걷기 시트는 상체 고정·다리만(포즈 템플릿과 프롬프트), 치마 유지. 근거: 사용자 요청, 운영 하객 11명의 상체 변화 측정. 걷기 프롬프트는 하객 2명으로 실제 호출해 확인했고, 남은 흔들림은 후처리 `UpperBodyLock`(상체와 손은 정지 칸, 다리만 포즈)으로 없앰.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·8·10·15장 — 걷기 시트: 보라 옷이면 남은 보라 지우기 건너뛰기, 머리 폭을 위 22% 같은 높이에서 재기, 자동 검사(`SheetCheck`, V14)로 관리자 "확인 필요" 표시, 관리자 응답에 포트폴리오 동의. 근거: 운영 하객 2명의 문제(옷 색·얼굴 크기), 실제 그림 15개로 기준 확인.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 10·15장 — 관리자 하객 목록에서 이름을 쓰기 전인 캐릭터도 후보 그림을 보여 줌 (`imageForAdmin`). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·10·15장 — 관리자 "삭제된 캐릭터" 목록과 완전 삭제 API, 하객 수(현황·상한)에서 삭제한 캐릭터 제외. 근거: 사용자 요청, 현황과 목록의 수가 다름. 개발 DB·R2 로 기록과 파일이 지워지는 것 확인.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 얼굴 방향 검사(`FaceDirection`): 오른쪽을 보는 후보는 사진을 뒤집어 한 번 다시, 걷기 시트는 칸마다 얼굴 방향을 직접 잼. 근거: 운영 하객 1명의 다리가 얼굴·몸과 반대 (사용자 확인), 실제 하객 11명으로 기준 확인.

## 2026-12-10

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후보 프롬프트 v15: 눈 높이는 얼굴의 15~22% 안에서 사진 속 크기대로, 피부는 한 단계 밝게 하되 사람마다의 차이는 남김 (실제 호출 확인 전). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후보 프롬프트 v14: 예쁘게 그리는 공통 규칙(큰 눈·속눈썹·볼터치)과 닮는 요소(머리모양·눈썹·눈꼬리·얼굴형)를 나눔 (실제 호출 확인 전). 근거: v13 하객 2명이 못생기게 나옴 (사용자 확인).

## 2026-12-08

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·10장 — `GET /capacity` 에 `full`(하객 인원 200명이 다 참) 추가, `CharacterService.full()`. 근거: 사용자 요청 — 200명이면 만들기 창을 열지 않고 안내.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후처리 4-1 `HeadNormalizer`: 범위 안의 후보는 목 위만 늘리거나 줄여 머리 폭/키를 0.42 로 (목 아래 8% 띠는 서서히), 걷기 시트는 모든 칸을 후보의 머리 폭에 맞춤. 근거: 하객 4명의 머리 비율이 0.40~0.44 로 제각각 (사용자 요청), 실제 4명에 적용해 확인.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 신부 참고 그림(`bride-style.png`)의 얼굴을 회색으로 비움, 후보 프롬프트 v13: 얼굴 생김새는 사진에서만(눈 모양·쌍꺼풀·눈썹·코·입·턱, 볼터치는 사진에 있을 때만). 근거: v12 하객 4명이 모두 신부 얼굴로 나옴 (사용자 확인).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8장 — 새 몸통 템플릿이 예전과 반대 방향이라 좌우를 되돌림 (새 신랑 그림은 반전 없이 써야 예전 방향). 근거: 사용자 확인.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 후보 프롬프트 v12: 도트가 보이는 중간 굵기(키 약 64픽셀, 매끈하면 틀림). 걷기 프롬프트에 ONE DIRECTION(모든 칸에서 머리와 몸을 같은 쪽으로, 한쪽 무늬는 같은 자리). 근거: v11 실제 호출 1명 — 도트 없이 매끈, 걷기 시트 몸통만 칸마다 반대 방향 (사용자 확인).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 하객 참고 그림 두 장(`body-template.png`, `bride-style.png`)을 새 신랑·신부로 다시 만듦. 후보 프롬프트 v11: 블록 수·"더 굵게" 문장을 빼고 참고 그림과 같은 잔 도트, 회색 머리와 같은 크기로. 걷기 프롬프트도 "큰 블록·굵은 외곽선" → "IMAGE 1 과 같은 도트 크기". 근거: v10 실제 호출 1장이 블록이 아주 굵게 나옴 + 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 하객 프롬프트 v10: 머리 크기를 새 신랑 비율(폭 40~44%, 높이 38%, 회색 머리보다 조금 작게), 외곽선 순수 검정. 머리 비율 검사 범위 0.44~0.52(목표 0.48) → 0.40~0.46(목표 0.42), 가짜 생성기도 0.43 으로 (실제 호출 확인 전). 근거: 사용자 요청 + 새 신랑 그림 실측 0.42.
* **Update**: `tools/character-art/README.md` 2-1 — 신랑·신부 대기 애니메이션을 `idle.py` 로 (AI 자세 몇 개 + 고른 정지 그림, 머리 폭·발 위치 맞추기). 근거: 사용자 요청.

## 2026-12-07

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·7·8·10·15장 — AI 사용 불가(402 크레딧 소진, 401/403)는 재시도하지 않고 `AI_UNAVAILABLE`, 이 실패는 다시 만들기 횟수를 깎지 않음, 관리자 현황 AI 경고(`AiHealth`). 근거: 개발 중 실제 크레딧 소진.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8장 — 캐릭터 프롬프트 v9: 도트를 굵게(약 40블록), 24색 이내, 부드러운 명암 문장 제거 (실제 호출 확인 전). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·10·12장 — 서버 잠금 `CHARACTER_CREATION`(값이 없으면 닫힘, 새로 만들기만 409 `CREATION_CLOSED`). 근거: 사용자 요청 (하객 화면 잠금은 버튼만 막아 API 로 AI 비용을 쓸 수 있었다).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·9·10·12·13장 — 저장소를 `STORAGE=local|r2` 로 고르게(`R2StorageService`), `private/` 키는 비공개(R2 별도 버킷, 로컬 `/files` 404), 캐릭터 그림은 만들 때마다 새 이름 + 1년 캐시, 저장소를 바꾸면 예전 파일을 옮겨야 함. 근거: 사용자 요청, 실제 R2 개발 버킷으로 확인.

## 2026-12-05

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·9·10·12장 — 후보·걷기 시트를 무손실 WebP 로 저장(`WebpEncoder`, 걷기 시트 약 1/3), AI 원본 키 규칙을 확장자와 무관하게. 저장소는 R2 로 옮길 예정으로 바로잡음 (12-04 에 "R2 로 옮기지 않음" 이라고 잘못 적었다). 근거: 사용자 요청.

## 2026-12-04

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — 다시 만들기를 다 썼을 때(`NO_RETRIES_LEFT`) 문구를 하객 화면과 같게. 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·10장 — 내 캐릭터 응답에 `hasPhoto`(실패 후 사진이 지워졌는지). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 1·12장 — 현재 상태를 최신으로(운영 배포됨, 캐릭터 만들기 개발 중, 예식 뒤 계획), 안 쓰는 `docker-compose.yml`·예전 걷기 시트 예시 그림 삭제, 내 캐릭터 응답에 `deleted`. 근거: 사용자 요청(문서 최신화·정리).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 15장 — 2027-05-01 에 관리자가 삭제한 캐릭터도 포트폴리오 비동의와 같이 소프트 삭제(`findPurgeTargets`). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·15장 — 보관 기간 삭제를 소프트 삭제로: 후보 행도 DELETE 하지 않고 그림 경로만 null (V13 로 null 허용). 근거: 사용자 요청.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·15장 — 관리자 삭제는 `deleted` 표시만(내용·파일 유지, 복구 가능), 2027-05-01 에는 포트폴리오 비동의 캐릭터만 내용·파일 삭제. 근거: 사용자 정정.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·15장 — 관리자 숨기기 → 삭제(`DELETE /api/admin/characters/{id}`, 내용을 지우고 `deleted` 흔적, V12), 보관 기간 2027-05-01 지나면 전체 삭제(`RetentionCleanup`). 근거: 사용자 결정.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·7·10장 — 캐릭터 만들기 동의: 필수(개인정보 수집·이용, 국외 이전)는 서버도 확인(`CONSENT_REQUIRED`), `V11` 로 `consented_at`·`portfolio_consent` 저장. 근거: 사용자 결정.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·8·10장 — 워커 동시 처리 3개(`CONCURRENCY`), 자리가 다 차면 새 만들기 거절(`GENERATION_BUSY`, `GET /api/characters/capacity`), 실패한 캐릭터의 사진 1시간 뒤 삭제(`FailedPhotoCleanup`). 근거: 사용자 결정.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — 생성 실패 기록에서 사진 Base64 제거(`ErrorSummary`), HTTP 클라이언트 로그 수준 INFO 고정. 근거: 사진은 개인정보라 로그·오류 기록에도 남으면 안 됨(사용자 요청).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8장 — 캐릭터 후보 4장 → 1장(고르는 단계 없음). 머리 비율 검사를 0.44~0.52 범위로(머리가 너무 큰 것도 다시), 둘 다 틀리면 목표 0.48 에 가까운 쪽. 후보 프롬프트 v8: 목표 모습(48 블록, 한 블록 외곽선, 2~3 단색)과 머리 크기 범위. 근거: 사용자가 고른 기준(0.49 좋음, 0.43·0.54 틀림), 사진 4장 x 2번 실제 호출.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 0·8·10·12·13장 — 걷기 시트를 Gemini 로: 6포즈 한 장(3x2, 2K) → `WalkSheetAssembler` 가 크기(머리 폭 + 목 아래 늘리기)·방향(칸마다 후보와 비교)·배치표(`WALK_LAYOUT`)로 12칸 시트. 후보: 얼굴 없는 몸통 템플릿(`body-template.png`), 프롬프트 v7(꼬마 비율 45%), 머리 비율 0.42 미만이면 한 번 더, AI 원본 보관. 근거: 사진 4장 실험 + 로컬 실제 호출로 하객 1명 전체 흐름 확인.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — Gemini 후보: 회색 템플릿 대신 좌우 반전 신랑(몸통) + 신부(그림체) 참고 그림, 프롬프트 v5(신랑 몸통에 입히기, 왼쪽 방향, 글자 금지). 후처리: 갇힌 배경을 번짐 빼기보다 먼저, 번짐 가장자리 8방향, 피부 0.18 밝히기. 근거: 같은 사진 3장으로 실제 호출 비교.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8장 — Gemini 결과 형식 PNG → JPEG (실제 API 는 JPEG 만 받음, 첫 실제 호출로 확인).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 8·10장 — Gemini 후보: 스타일 템플릿을 두 번째 이미지로, 새 프롬프트(표정은 사진, 앉은·잘린 사진도 서 있게, 로고 제거, 여러 명이면 한 명).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 7·10장 — 캐릭터 유효성 검사: 이름 10자·메시지 50자, 빈 값 `NAME_REQUIRED`/`DIALOGUE_REQUIRED`, 사진 없음 `PHOTO_REQUIRED`.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md), index — 프로젝트 이름에서 "도트" 를 빼 "웨딩 방명록" 으로 (화면 제목, 링크 미리보기 제목, 관리자 화면 제목).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 마이그레이션 — `V10__wedding_time_1050.sql` 예식 시각 11:00 → 10:50.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) StorageService — 갤러리 사진은 Vercel CDN 만 1년 보관(`GalleryCdnCacheFilter`), 하객 브라우저에는 no-store(웨딩 사진은 개인정보), 운영 CORS 허용 주소에 관리자 주소. 근거: 운영 사진 다운로드 측정(Vercel 경유 1.7~3초 vs Railway 직접 0.5초).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 6·10·15장 — 기기 ID localStorage 사본(`X-Device-Id`), 관리자 캐릭터 숨기기, 숨긴 캐릭터 내용 숨김.

## 2026-12-03

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 13장 — gradlew 실행 권한 문제로 Railway 빌드 실패 → 수정.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 13장 — Railway 배포 메모 (PORT, Volume, 운영 환경변수).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·15장 — V9 갤러리 사진 순서(`position`), `PUT /api/admin/gallery/order`.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md), index — 프로젝트 이름을 "도트 웨딩 방명록" 으로 (예시 사이트 이름 "Pixel Guestbook / 픽셀 방명록" 과 겹치지 않게).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 15장 — 신랑·신부 멘트 상한 40 → 100자.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 4·15장 — V8 신랑·신부 말풍선 멘트(공백 정리, 40자 상한).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) 12장 — 신랑·신부 대기 애니메이션 완성, 하객 화면 단상에 표시. `convert.py sheet` 는 줄마다 다른 캐릭터 크기를 키에 맞춰 맞춘다.

## 2026-12-02

* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — 15장 추가: 예식 정보·웨딩 갤러리·관리자 API, 관리자 토큰 필터, V7 (상한 200).
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — 만들기 순서를 예시 방명록과 같게: 사진 → 후보(한 장씩) → 고르며 이름·메시지 → 정원에서 입장 대기. V6, `choose` 에 이름·메시지, 만드는 중에도 후보 내려주기.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md), [Naming](conventions/naming.md) — 기본 캐릭터 제거 (API 3개, `CharacterPreset`, `PresetAssets`, 임시 그림, V5 로 `preset` 컬럼 삭제), 실패 후 다시 시도 2번 → 5번. 사용자 결정: 사진 없는 하객은 참여하지 않고, 실패하면 다시 시도로 해결.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — 후처리를 64px 진짜 도트에서 192px 부드러운 축소로 변경 (칸 복원 `descalePixelArt` 제거), 마젠타 번짐 빼기 추가. 근거: 실제 신랑·신부 그림의 64px 결과가 AI 그림과 달라진다는 사용자 피드백, 하객 화면에서 128/192 비교.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — 후처리 0단계 `descalePixelArt`(AI 도트의 칸을 찾아 원래 도트로 복원) 추가. 실제 신랑·신부 생성 결과에서 64px 축소 시 얼굴이 깨지는 문제 근거.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — 후처리에 갇힌 배경 지우기 추가, `tools/character-art`(프롬프트와 변환 도구) 추가.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md), [Naming](conventions/naming.md) — 실패 이유(PHOTO_REJECTED / SERVICE_ERROR), 실패 후 다시 만들기(기기당 2번, `POST /me/retry`), 후보 칸별 생성·저장(빠진 칸만 재시도), 원본 사진 삭제 시점, V4 마이그레이션.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md), [Naming](conventions/naming.md) — 기본 캐릭터 API 경로 변경: `POST /preset` → `POST /api/characters`(JSON), `POST /me/preset` → `PUT /me/preset`. 실제 DB 로 V3 적용과 전체 흐름 확인.
* **Create**: [index](index.md), log, [Naming conventions](conventions/naming.md) — claude-template 의 문서 규칙을 이 레포에 맞춰 적용. 네이밍은 기존 코드(단수형 테이블 등)를 기준으로 썼다.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — frontmatter(sources) 추가. 다시 만들기 제거, 기본 캐릭터(여자/남자) 추가를 반영 (V3 마이그레이션, `CharacterPreset`, `PresetAssets`, 새 API 3개).
