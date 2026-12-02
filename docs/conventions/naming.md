---
type: Reference
title: Naming conventions
description: 한 개념에는 영문 식별자 하나 — DB · JSON · URL · 타입이 같은 어근을 쓰고, 표기법만 계층마다 다르다. 프론트 레포도 이 문서를 따른다.
tags: [naming, conventions, database, api]
status: draft
generated: { by: claude-code/opus-5.5, at: 2026-12-02T02:00:00Z }
sources:
  - { id: migrations, resource: ../../src/main/resources/db/migration/, title: 테이블 정의 }
  - { id: character-controller, resource: ../../src/main/java/com/wedding/guestbook/character/CharacterController.java, title: API 경로 }
---

# 원칙

**한 개념 = 영문 식별자 하나.** 같은 것을 여기서는 `guest`, 저기서는 `visitor` 로 부르지 않는다.
프론트(`wedding-frontend`)와 백엔드가 이 문서 하나를 공유한다.

```
guest_character  ↔  guestCharacter / Character  ↔  /api/characters  ↔  GuestCharacter
   DB 테이블            JSON · TS 타입                 URL 경로              엔티티
```

`snake_case` 는 DB, `camelCase` 는 JSON 과 코드, `kebab-case` 는 URL 과 파일명(프론트), `PascalCase` 는 타입.

**약어 금지.** `char`, `cand`, `gb` 같은 것을 쓰지 않는다. 허용: `id`, `url`, `api`, `og`, `qr`.

# DB

이 프로젝트는 처음부터 **단수형 테이블**을 썼다. 새 테이블도 단수형으로 맞춘다 (섞이는 것이 어느 쪽이든 나쁘다).

| 대상 | 규칙 | 예 |
|---|---|---|
| 테이블 | snake_case **단수형** | `guest_character`, `generation_job` |
| 엔티티 | PascalCase 단수형 | `GuestCharacter` ↔ `guest_character` |
| 컬럼 | snake_case, 엔티티 필드는 camelCase (Hibernate 가 자동 변환) | `image_key` ↔ `imageKey` |
| 기본키 · 외래키 | 기본키 `id`, 외래키 `{참조 단수}_id` | `character_id`, `guestbook_id` |
| 시각 | `_at`, 항상 `timestamptz` | `created_at`, `wedding_at` |
| 참 · 거짓 | 형용사 하나 또는 `is_` · `has_` | `hidden` |
| 저장소 파일 경로 | `_key` (URL 이 아니라 저장소 안의 키) | `photo_key`, `sprite_key` |
| 상태 값 | `varchar` + Java enum, 값은 UPPER_SNAKE | `PENDING_CANDIDATES`, `QUEUED` |
| 인덱스 | `{table}_{용도}_idx` | `guest_character_sync_idx` |
| 마이그레이션 | `V{n}__{무엇을_했는지}.sql` | `V3__preset_characters_and_no_regeneration.sql` |

# API

| 대상 | 규칙 | 예 |
|---|---|---|
| 접두사 | `/api` | |
| 경로 | 복수형 리소스 | `GET /api/characters` |
| 나 자신 (기기 쿠키 기준) | `/me/...` | `GET /api/characters/me` |
| 내 캐릭터에 하는 동작 | `POST /me/{동사}` | `POST /api/characters/me/choose`, `POST /api/characters/me/retry` |
| 부모에 하나뿐인 값 | 단수, `PUT` | `PUT /api/characters/me/preset` |
| 같은 리소스를 만드는 다른 방법 | 경로를 나누지 않고 본문 형식으로 구분 | `POST /api/characters` (multipart: 사진 / JSON: 기본 캐릭터) |
| JSON 필드 | camelCase | `imageUrl`, `queuePosition`, `syncCursor` |
| 상태 값 (응답) | 소문자 snake | `pending_candidates`, `choosing` — DB 의 UPPER_SNAKE 를 응답 DTO 가 바꾼다 |
| 파일 주소 (응답) | `_key` 가 아니라 `Url` | `imageUrl` = `/files/...` |
| 에러 응답 | `{ code, message }`, code 는 UPPER_SNAKE | `ALREADY_CREATED`, `GUESTBOOK_FULL` |

에러 코드 접두사: 없음/잘못됨은 `NO_` · `INVALID_`, 상태가 안 맞으면 `NOT_{기대한 상태}` (`NOT_CHOOSING`, `NOT_FAILED`),
꼭 있어야 하는 값이 빠지면 `{값}_REQUIRED` (`PHOTO_REQUIRED`). 횟수를 다 쓰면 `NO_{무엇}_LEFT` (`NO_RETRIES_LEFT`).

# 파일

| 대상 | 규칙 | 예 |
|---|---|---|
| Java | 클래스명 = 파일명, 기능 패키지 안에 | `character/CharacterService.java` |
| Java 테스트 | `src/test/java` 의 같은 패키지, `{대상}Test` | `generation/GenerationJobTest.java` |
| TS (프론트) | camelCase 파일명 (기존 관례) | `createCharacter.ts`, `comingSoon.ts` |
| 문서 | 고정 문서는 대문자(`ARCHITECTURE.md`), 나머지는 kebab-case | `docs/conventions/naming.md` |

# 용어 표

| 한글 표준 표기 | 영문 식별자 | 테이블 | URL |
|---|---|---|---|
| 방명록 (부부 1쌍) | guestbook | `guestbook` | — |
| 하객 캐릭터 | guestCharacter (API 에서는 character) | `guest_character` | `/api/characters` |
| 후보 이미지 | candidate | `character_candidate` | `candidates` (응답 필드) |
| 기본 캐릭터 | preset | `guest_character.preset` | `/api/characters/presets` |
| 이미지 생성 작업 | generationJob | `generation_job` | — |
| 실패 이유 | failureReason | `guest_character.failure_reason` | `failureReason` (응답 필드) |
| 실패 후 다시 만들기 | retry | `guest_character.retry_count` | `/api/characters/me/retry`, `retriesLeft` |
| 걷기 스프라이트시트 | spriteSheet / sprite | `sprite_key` | `sprite.url` (응답 필드) |
| 축하 메시지 (말풍선) | dialogue | `dialogue` | `dialogue` |
| 기기 ID | deviceId | `device_id` | 쿠키 `wg_device` |
