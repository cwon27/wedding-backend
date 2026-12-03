---
type: Log
---

# Log

<!-- 최신 날짜가 위. 한 줄에 무엇을, 어느 문서에, 근거가 무엇인지. -->

## 2026-12-04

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
