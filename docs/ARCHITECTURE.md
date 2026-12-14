---
type: Reference
title: 구조와 동작 설명 (백엔드)
description: 계층, 설정, DB 와 Flyway, 기기 구분, 캐릭터 API, 이미지 생성 대기열, 저장소, 테스트, 실행 방법.
status: stable
generated: { by: claude-code/opus-5.5, at: 2026-12-14T08:11:11Z }
sources:
  - { id: character, resource: ../src/main/java/com/wedding/guestbook/character/, title: 캐릭터 API · 규칙 }
  - { id: generation, resource: ../src/main/java/com/wedding/guestbook/generation/, title: 대기열 · 워커 · 생성기 · 후처리 }
  - { id: guestbook, resource: ../src/main/java/com/wedding/guestbook/guestbook/, title: 예식 정보 · 웨딩 갤러리 }
  - { id: admin, resource: ../src/main/java/com/wedding/guestbook/admin/, title: 관리자 API · 토큰 필터 }
  - { id: device, resource: ../src/main/java/com/wedding/guestbook/device/, title: 기기 쿠키 }
  - { id: storage, resource: ../src/main/java/com/wedding/guestbook/storage/, title: 파일 저장 }
  - { id: config, resource: ../src/main/java/com/wedding/guestbook/config/, title: 설정 · CORS }
  - { id: migrations, resource: ../src/main/resources/db/migration/, title: 테이블 정의 }
  - { id: application-yml, resource: ../src/main/resources/application.yml, title: 설정 파일 }
---

# 웨딩 방명록 — 구조와 동작 설명 (백엔드)

> 프론트엔드 설명은 `wedding-frontend` 레포의 `docs/ARCHITECTURE.md` 에 있다.
> 이 문서는 develop 브랜치의 코드를 설명한다. 구조가 바뀌면 함께 고친다 (갱신 시각은 위 `generated.at`, 변경 이력은 `docs/log.md`).

## 목차

0. [큰 그림](#0-큰-그림)
1. [레포 구조](#1-레포-구조)
2. [요청이 흐르는 계층](#2-요청이-흐르는-계층)
3. [설정](#3-설정-applicationyml--env--appproperties)
4. [DB 와 Flyway](#4-db-와-flyway)
5. [Entity 와 Repository](#5-entity-와-repository-jpa)
6. [로그인 없이 기기 구분](#6-로그인-없이-기기-구분-device)
7. [캐릭터 API](#7-캐릭터-api-character)
8. [이미지 생성 대기열](#8-이미지-생성-대기열-generation)
9. [저장소와 오류 처리](#9-저장소와-오류-처리)
10. [테스트](#10-테스트)
11. [요청 하나를 끝까지 따라가기](#11-요청-하나를-끝까지-따라가기)
12. [현재 상태와 알려진 약점](#12-현재-상태와-알려진-약점)
13. [실행 방법](#13-실행-방법)
14. [공부 순서와 확인 질문](#14-공부-순서와-확인-질문)

---

## 0. 큰 그림

하객 입장에서 보면:

1. 청첩장 링크를 열면 식장 배경이 나오고, 다른 하객들의 픽셀 캐릭터가 돌아다닌다.
2. "캐릭터 만들기"에서 **사진**을 올린다 (사진 없이는 만들 수 없다).
3. 후보 칸 4개가 바로 뜨고, 나를 닮은 후보가 한 장씩 채워진다. 결과가 마음에 안 든다고 다시 뽑는 기능은 없다.
4. 하나를 고르고 **이름과 축하 메시지**를 쓴다 (예시 방명록과 같은 순서).
5. 창이 닫히고, 고른 캐릭터가 정원 단상 앞에 "입장 대기 중..." 으로 서 있다가 걷기 애니메이션이 준비되면 걸어 다닌다.
   생성에 실패하면 "잠시 후 다시" 또는 "다른 사진으로 다시" 시도할 수 있다 (기기당 5번, 남은 횟수는 화면에 보여 주지 않는다).

```
┌─────────────── 휴대폰 브라우저 ───────────────┐
│ guest-web (하객 화면)     admin-web (관리자)   │   ← wedding-frontend 레포
└──────────────┬────────────────────────────────┘
               │ HTTP (/api/...)
┌──────────────▼────────────────────────────────┐
│ Spring Boot 백엔드                              │   ← wedding-backend 레포 (이 레포)
│  - API (캐릭터 만들기, 목록)                     │
│  - 대기열 워커 (이미지 생성은 오래 걸려서 뒤에서 처리) │
└───────┬──────────────┬──────────────┬─────────┘
        │              │              │
   Supabase DB    이미지 저장소      AI 서비스
   (PostgreSQL)   (로컬 폴더 또는     (Gemini: 후보, 걷기)
                   Cloudflare R2)
```

**핵심 설계**: AI 이미지 생성은 수십 초가 걸린다. 하객 요청을 그동안 붙잡지 않도록
**"작업을 대기열에 넣고 바로 응답 → 뒤에서 워커가 처리 → 화면은 주기적으로 상태 확인"** 구조로 만들었다.

---

## 1. 레포 구조

프론트와 백엔드는 배포되는 곳이 달라서(프론트: S3, 백엔드: EC2 예정) 레포를 나눴다.

```
wedding-backend/
├─ src/main/java/com/wedding/guestbook/
│  ├─ character/       하객 캐릭터 (API, 규칙, DB 접근)
│  ├─ generation/      이미지 생성 대기열, 워커, 생성기, 후처리
│  │  └─ gemini/       Gemini 후보 생성기
│  ├─ device/          로그인 없이 기기 구분 (쿠키)
│  ├─ guestbook/       방명록(부부 정보)
│  ├─ storage/         이미지 파일 저장
│  ├─ common/          공통 오류 처리
│  └─ config/          설정값, CORS
├─ src/main/resources/
│  ├─ application.yml  설정 파일
│  └─ db/migration/    테이블 정의 SQL (Flyway)
├─ src/test/           테스트
├─ tools/character-art/ 신랑·신부 그림 만들기: 프롬프트(README)와 형식 변환 도구
├─ docs/               이 문서
├─ .env                DB 비밀번호, API 키 (git 에 올라가지 않음)
├─ .env.example        .env 양식 (git 에 올라감)
├─ Dockerfile        배포용 (Railway 가 이걸로 빌드)
└─ build.gradle        라이브러리 목록
```

### 패키지를 나누는 방식

지금은 **기능별(package by feature)** 로 나뉘어 있다. 다른 방식과 비교하면:

| | 계층별 (controller/, service/, dto/ …) | 기능별 (character/, generation/ …) | 절충형 (character/controller/ …) |
|---|---|---|---|
| 처음 보는 사람 | 익숙한 구조 | 기능을 알면 쉬움 | 쉬움 |
| 기능 하나 수정 | 폴더 여러 개를 오감 | 한 폴더 안에서 끝남 | 한 기능 폴더 안에서 끝남 |
| 프로젝트가 커질 때 | service/ 에 파일이 수십 개 섞임 | 기능 단위로 유지 | 기능 단위로 유지 |
| 많이 쓰는 곳 | SI, 전통적인 회사 프로젝트 | 스프링 공식 예제, DDD | 국내 서비스 회사에서 흔함 |

둘 다 실무에서 쓰는 방식이고 정답은 없다. 이 프로젝트는 절충형으로 바꾸는 것을 검토 중이다.

---

## 2. 요청이 흐르는 계층

```
HTTP 요청 → Filter → Controller → Service → Repository → DB
                       (입구)      (규칙)      (DB 접근)
```

| 계층 | 예 | 하는 일 |
|---|---|---|
| Filter | `DeviceIdFilter` | 모든 요청 앞단의 공통 처리 (기기 쿠키 발급) |
| Controller | `CharacterController` | URL 과 메서드를 연결, 요청을 받아 응답 형식으로 돌려줌 |
| Service | `CharacterService` | "기기당 1개", "선택은 한 번만" 같은 업무 규칙 |
| Repository | `GuestCharacterRepository` | DB 조회와 저장 |
| Entity | `GuestCharacter` | DB 테이블 한 줄을 자바 객체로 표현 |

규칙을 컨트롤러가 아닌 서비스에 모으는 이유: 한곳에 있어야 테스트하기 쉽고, 다른 API(예: 관리자)에서도 재사용할 수 있다.

---

## 3. 설정: application.yml + .env + AppProperties

```yaml
spring:
  config:
    import: optional:file:.env[.properties]   # .env 파일을 설정값으로 읽음
  datasource:
    url: ${DB_URL}                            # .env 의 DB_URL 값으로 치환
app:
  generation:
    candidates: ${CANDIDATE_GENERATOR:fake}   # 값이 없으면 기본값 fake
```

- `${이름:기본값}`: 환경변수나 `.env` 에서 값을 가져오고, 없으면 기본값을 쓴다.
- 비밀번호와 API 키는 `.env` 에만 둔다. `application.yml` 은 GitHub 에 올라가지만 `.env` 는 `.gitignore` 에 있어 올라가지 않는다.

`app.*` 값은 `AppProperties` record 하나로 묶어 쓴다.

```java
@ConfigurationProperties("app")
public record AppProperties(Cors cors, Device device, Generation generation) { ... }
```

`@Value("${app...}")` 문자열을 곳곳에 쓰면 오타를 알아채기 어렵다. 타입이 있는 객체로 모아
`props.generation().candidates()` 처럼 쓴다.

---

## 4. DB 와 Flyway

테이블은 `db/migration/V1__init.sql` 에서 만들고, 이후 변경은 V2, V3 … 로 쌓인다.

| 테이블 | 담는 것 | 핵심 컬럼 |
|---|---|---|
| `guestbook` | 방명록 (부부 1쌍 = 1줄) | 신랑·신부 이름, 예식 일시, 상태(OPEN/READ_ONLY), 최대 캐릭터 수 |
| `guest_character` | 하객 캐릭터 | 기기 ID, 이름, 메시지, 상태, 실패 이유, 다시 시도 횟수, 사진·이미지·스프라이트 경로 |
| `character_candidate` | 후보 이미지 | 어느 캐릭터의 몇 번째(slot)인지. `round` 는 다시 만들기가 없어져 항상 0 |
| `generation_job` | 이미지 생성 대기열 | 작업 종류(CANDIDATES/SPRITE), 상태(QUEUED/RUNNING/DONE/FAILED), 시도 횟수 |

가장 중요한 제약:

```sql
create table guest_character (
    ...
    unique (guestbook_id, device_id)   -- 한 방명록에서 기기당 캐릭터 1개
);
```

"기기당 1개"를 코드뿐 아니라 DB 에서도 강제한다. 코드에 버그가 있거나 요청이 동시에 와도 DB 가 두 번째 저장을 거부한다.

**Flyway** 는 이 SQL 파일들을 자동 실행하는 도구다. 서버가 시작할 때 `flyway_schema_history` 를 보고 아직 실행하지 않은 파일만 실행한다.
테이블을 바꾸려면 기존 파일을 고치지 말고 `V3__...sql` 을 새로 추가한다 (실행된 파일을 고치면 Flyway 가 오류를 낸다).

- `V2__seed_guestbook.sql`: 방명록 데이터(문형준 ♥ 김채송, 2027-04-10 11:00 KST — V10 에서 10:50 으로 바꿨다)
- `V3__preset_characters_and_no_regeneration.sql`: `regen_count` 컬럼 삭제, `preset` 컬럼 추가 (기본 캐릭터, V5 에서 다시 삭제).
- `V4__failure_reason_and_retry.sql`: `failure_reason`(실패 이유), `retry_count`(실패 후 다시 만들기 횟수) 추가.
- `V7__wedding_info_gallery_and_200_guests.sql`: 하객 상한 200, 예식 정보 칸(장소·주소·교통·양가 계좌 jsonb), `gallery_photo` 표.
- `V6__name_and_dialogue_after_choosing.sql`: 이름·메시지를 후보를 고를 때 받도록 바꿔서 `not null` 해제.
- `V8__couple_messages.sql`: 신랑·신부 말풍선 멘트 칸 (15장).
- `V9__gallery_photo_position.sql`: 갤러리 사진 순서 칸 (15장).
- `V10__wedding_time_1050.sql`: 예식 시각 11:00 → 10:50 (관리자 화면에서 이미 바꿨으면 그대로)
- `V11__character_consent.sql`: 동의 기록 — `consented_at`(필수 동의 시각, 예전 캐릭터는 null), `portfolio_consent`(선택 동의, 기본 false)
- `V13__candidate_image_nullable.sql`: 보관 기간이 끝난 캐릭터를 소프트 삭제할 때 후보 행을 남기고 그림 경로만 비우려고 `character_candidate.image_key` 에 null 허용
- `V12__hidden_to_deleted.sql`: 관리자 "숨기기" 를 "삭제" 로 바꾸면서 `hidden` 칸 이름을 `deleted` 로 (삭제 표시. 관리자 삭제는 내용을 남기고, 보관 기간이 끝난 포트폴리오 비동의 캐릭터는 내용까지 비운다)
- `V14__sprite_issues.sql`: 걷기 시트 자동 검사 결과 칸 (쉼표로 이은 `SheetIssue`, null 이면 문제 없음)
- `V5__remove_preset_characters.sql`: 기본 캐릭터를 없애서 `preset` 컬럼 삭제. V3 을 고치지 않고 새 파일로 되돌렸다 (위 규칙).
  V1 의 `regen_count` 줄을 지우는 대신 새 파일을 만든 이유가 위 규칙이다.
- Supabase 의 "automatic RLS" 옵션이 public 스키마에 함수(`rls_auto_enable`)를 만들어 두어 Flyway 가 "비어 있지 않은 DB" 라며 멈췄다.
  `baseline-on-migrate: true` + `baseline-version: 0` 으로 "현재 상태를 버전 0 으로 보고 V1 부터 실행" 하게 했다.
  (`baseline-version` 을 기본값 1 로 두면 V1 이 건너뛰어진다.)

---

## 5. Entity 와 Repository (JPA)

```java
@Entity
@Table(name = "guest_character")
public class GuestCharacter {
    @Id private UUID id;
    private String name;
    @Enumerated(EnumType.STRING) private CharacterStatus status;   // DB 에 "CHOOSING" 같은 문자열로 저장
    @Enumerated(EnumType.STRING) private FailureReason failureReason;   // 컬럼 failure_reason 에 "PHOTO_REJECTED" 같은 문자열
    ...
}
```

Repository 는 인터페이스만 선언하면 스프링이 구현을 만든다.

```java
public interface GuestCharacterRepository extends JpaRepository<GuestCharacter, UUID> {
    Optional<GuestCharacter> findByGuestbookIdAndDeviceId(Long guestbookId, String deviceId);
    // → where guestbook_id = ? and device_id = ?
}
```

`ddl-auto: validate`: JPA 가 테이블을 만들지 않고, 엔티티와 테이블이 맞는지만 검사한다. 테이블은 Flyway 만 관리한다.

### 캐릭터 상태 흐름 (`CharacterStatus`)

백엔드와 프론트 전체의 기준이다.

```
사진으로 만들기:
PENDING_CANDIDATES ──(워커: 후보)──▶ CHOOSING ──(하객 선택)──▶ PENDING_SPRITE ──(워커: 걷기 시트)──▶ COMPLETE
        │                                                        │
        └──── 사진 거절 / 재시도 3번 실패 ──▶ FAILED ◀─────────────┘

FAILED ──(다시 만들기, 기기당 5번)──▶ PENDING_CANDIDATES 또는 PENDING_SPRITE (실패한 단계로 돌아감)
```

FAILED 에는 이유(`failure_reason`)가 붙는다. 하객 화면은 이 값으로 안내와 버튼을 고른다.

| 이유 | 언제 | 다시 만들기 |
|---|---|---|
| `PHOTO_REJECTED` | AI 가 사진을 거절 (응답에 이미지 없음, 대부분 안전 정책) | 같은 사진은 소용없어서 **새 사진 필수** |
| `SERVICE_ERROR` | 시간 초과, 요청 몰림, AI 서버 오류로 재시도 3번 다 실패 | 같은 사진으로 다시 (원하면 새 사진도 가능) |
| `AI_UNAVAILABLE` | AI 를 지금 쓸 수 없다: 선불 크레딧 소진(402), API 키·권한 문제(401, 403). 재시도 없이 바로 | 같은 사진으로 다시. **횟수를 깎지 않고, 5번을 다 썼어도 가능** (하객 잘못이 아니다) |

후보 단계에서 포기했더라도 **후보가 한 장이라도 저장돼 있으면 FAILED 가 아니라 CHOOSING** 으로 보낸다. 돈 들인 결과를 버리지 않는다.

---

## 6. 로그인 없이 기기 구분: device/

`DeviceIdFilter` 가 `/api/` 요청마다 동작한다.

```java
String deviceId = readCookie(request, "wg_device")
        .filter(DeviceIdFilter::isValid)              // UUID 형식인지
        .orElseGet(() -> {                            // 쿠키가 없으면 새로 발급
            String issued = UUID.randomUUID().toString();
            ResponseCookie cookie = ResponseCookie.from("wg_device", issued)
                    .httpOnly(true)                   // 자바스크립트로 읽거나 조작 불가
                    .maxAge(...)                      // 1년
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
            return issued;
        });
request.setAttribute(ATTRIBUTE, deviceId);           // 컨트롤러가 꺼내 쓰도록 요청에 붙임
```

`@DeviceId` + `DeviceIdArgumentResolver` 는 컨트롤러에서 편하게 꺼내 쓰기 위한 장치다.

```java
public MyCharacterResponse mine(@DeviceId String deviceId) { ... }
```

스프링이 컨트롤러를 부를 때 `@DeviceId` 파라미터를 리졸버에게 채워 달라고 하고, 리졸버는 필터가 붙여 둔 값을 넣는다.

**쿠키만 지운 경우 (localStorage 사본)**: 필터가 응답 헤더 `X-Device-Id` 로 기기 ID 를 알려 주고, 하객 화면이 localStorage 에 보관했다가
매 요청에 같은 헤더로 보낸다. **쿠키가 없을 때만** 이 사본으로 같은 ID 를 되살리고 쿠키를 다시 준다 (쿠키가 있으면 쿠키가 이긴다).
- 보안: 쿠키 값도 원래 사용자가 바꿀 수 있는 값이라 헤더를 받아 줘도 새로 열리는 구멍은 없다. 남의 ID 를 쓰려면 무작위 UUID(122비트)를 맞혀야 한다.
  HttpOnly 쿠키와 달리 localStorage 는 페이지 스크립트가 읽을 수 있지만, 기기 ID 로 할 수 있는 일은 "내 캐릭터" 진행뿐이고 하객 입력은 HTML 로 해석하지 않아(XSS 없음) 훔칠 길이 없다.
- UUID 검사는 `UUID.fromString(v).toString().equalsIgnoreCase(v)` — `fromString` 만으로는 "1-1-1-1-1" 같은 짧은 값도 통과한다.
- 다른 주소에서 부를 때도 읽을 수 있게 CORS `exposedHeaders` 에 넣었다.

**한계**: 카카오톡 인앱 브라우저와 Safari 는 쿠키와 localStorage 를 따로 쓰고, 시크릿 모드나 "사이트 데이터 전체 삭제" 는 사본까지 지워서 새 기기로 보인다.
결혼식 하객 용도라 허용하고, 대신 방명록 최대 인원(`max_characters`)으로 비용 상한을 둔다.
IP 차단(식장 와이파이를 같이 씀)이나 브라우저 지문(같은 기종 아이폰끼리 겹침)은 정상 하객을 막을 수 있어 쓰지 않는다.

---

## 7. 캐릭터 API: character/

### API

| API | 하는 일 |
|---|---|
| `GET /api/characters?since=...` | 정원에 보여줄 캐릭터 목록 (바뀐 것만) |
| `POST /api/characters` (multipart) | 사진만 업로드 → 후보 생성 작업 등록 (이름·메시지는 고를 때) |
| `GET /api/characters/capacity` | 지금 새로 만들 수 있는지 `{ busy, full }` — busy: AI 작업 자리가 다 참, full: 하객 인원(200명)이 다 참. 하객 화면이 만들기 창을 열기 전에 확인 |
| `GET /api/characters/me` | 내 캐릭터 진행 상태 (대기 순번, 지금까지 만들어진 후보 포함) |
| `POST /api/characters/me/choose` | 후보 선택 + 이름·메시지 (`candidateId`, `name`, `dialogue`) → 걷기 시트 생성 작업 등록 |
| `POST /api/characters/me/retry` (multipart, photo 선택) | 실패한 뒤 다시 만들기 (기기당 5번) |

### since 커서 폴링

하객 화면은 10초마다 새 캐릭터를 확인한다. 매번 전체를 받지 않도록 응답에 `syncCursor`(마지막으로 바뀐 시각)를 주고,
다음 요청에서 `since=그 시각` 을 보내면 그 뒤로 바뀐 것만 돌려준다.

```java
List<GuestCharacter> changed = since == null
        ? characters.findByGuestbookIdOrderByUpdatedAtAsc(guestbookId)
        : characters.findByGuestbookIdAndUpdatedAtGreaterThanEqualOrderByUpdatedAtAsc(guestbookId, since);
```

"같거나 큰"(`GreaterThanEqual`)을 쓰는 이유: 같은 시각에 두 캐릭터가 바뀌었을 때 하나를 놓치지 않기 위해서. 중복은 프론트가 id 로 덮어쓴다.

### 만들기 순서: 사진 먼저, 이름·메시지는 고를 때

예시 방명록과 같은 순서로 바꿨다: 사진 → 후보 → 고르면서 이름·메시지 입력.

- 사진을 올린 순간에는 이름·메시지가 없다. `V6` 에서 `name`, `dialogue` 컬럼의 `not null` 을 풀었다.
- 이름·메시지 검사는 `choose()` 맨 앞에서 한다 (앞뒤 공백을 뺀 글자 수). 비었으면 400 `NAME_REQUIRED` / `DIALOGUE_REQUIRED`("이름을 입력해 주세요."),
  이름 10자·메시지 50자(`MAX_NAME_LENGTH` / `MAX_DIALOGUE_LENGTH`, 하객 화면 `@wedding/api` 와 같은 값)를 넘으면 400 `INVALID_TEXT`("이름은 10자까지 쓸 수 있어요."). 모두 조건부 UPDATE 전이라 아무것도 바뀌지 않는다.
  컬럼은 V1 의 varchar(20) / varchar(100) 그대로 — 상한을 줄이는 것은 서비스 검사만으로 충분하다.
- **비속어는 하트로 (`ProfanityFilter`)**: 이름·메시지를 저장하기 직전에 한글 한 글자마다 ❤️ 하나로 바꾼다 ("씨발 좆같네" → "❤️❤️ ❤️같네", 영어는 두 글자에 하나). 막지 않고 바꿔서 저장한다.
  놓치는 것보다 멀쩡한 말을 바꾸는 쪽이 더 나빠서, 다른 말에 섞이는 단어는 앞뒤 글자를 같이 본다(시발점, 다시발전, 에섹스). "보지 못해서", "자지 말고" 처럼 구별할 수 없는 단어는 넣지 않았다 — 관리자가 보고 지운다.
  글자 수(10자·50자)는 바꾸기 전 글로 검사한다. 하트는 두 글자로 저장되지만 컬럼이 상한의 두 배(varchar 20·100)라 들어간다. 이미 저장된 글은 바꾸지 않는다.
- **동의**: 사진 고르기 화면의 체크박스 값을 사진과 같은 multipart 로 받는다 (`privacyConsent`, `overseasConsent` 필수, `portfolioConsent` 선택).
  필수 둘 중 하나라도 없으면 400 `CONSENT_REQUIRED` — 화면이 먼저 막지만 화면을 거치지 않은 요청도 있을 수 있어 서버가 한 번 더 확인한다 (사진을 저장하기 전).
  동의한 시각(`consented_at`)과 포트폴리오 동의(`portfolio_consent`)를 캐릭터에 저장한다. 포트폴리오에는 동의한 캐릭터만 쓴다.
- 사진이 없거나 빈 파일이면 `create()` 가 400 `PHOTO_REQUIRED`("사진을 선택해 주세요."), 사진이 아닌 형식이면 `INVALID_PHOTO`. 저장·대기열 등록 전에 막는다.
- 조건부 UPDATE 가 `imageKey`, `name`, `dialogue`, `status` 를 한 문장으로 바꾼다. 연타해도 한 번만 성공한다.
- 정원(`GET /api/characters`)은 모든 상태를 내려주고, 프론트가 **이름이 있는(= 고른) 캐릭터만** 보여 준다.
- `currentCandidates()` 는 만드는 중(`PENDING_CANDIDATES`)에도 지금까지 저장된 후보를 내려준다. 후보는 칸마다 따로 저장되므로
  (아래 처리기 참고) 하객 화면이 2초마다 확인하며 칸을 한 장씩 채운다.

### 만들기: create()

```java
if (!creationOpen) throw conflict("CREATION_CLOSED", "지금은 캐릭터를 만들 수 없어요.");   // 서버 잠금 (아래)
if (guestbook.getStatus() == READ_ONLY) throw conflict("GUESTBOOK_CLOSED", ...);
if (characters.findByGuestbookIdAndDeviceId(...).isPresent()) throw conflict("ALREADY_CREATED", ...);
if (characters.countByGuestbookId(...) >= guestbook.getMaxCharacters()) throw conflict("GUESTBOOK_FULL", ...);
storage.put(photoKey, bytes(photo), ...);                         // 사진 저장
characters.saveAndFlush(character);                               // PENDING_CANDIDATES 로 저장
jobs.save(GenerationJob.queue(character.getId(), CANDIDATES));    // 대기열에 작업 추가
return character;                                                  // AI 를 기다리지 않고 바로 응답
```

**서버 잠금 (`CHARACTER_CREATION`)**: 하객 화면의 잠금(`VITE_CHARACTER_CREATION`)은 버튼만 막아서, API 를 직접 부르면 새 기기(쿠키)마다 AI 비용을 쓸 수 있었다.
그래서 서버도 `open` 일 때만 새로 만들기를 받는다.
- **값이 없으면 닫힌다**: 운영에 넣는 걸 잊어도 비용이 새지 않는 쪽으로. 로컬 `.env` 는 `open`.
- `open`·`closed`·빈 값 말고는(`true`, `Open` 같은 오타) 서버가 시작하지 않는다 — 열린 줄 알았는데 닫혀 있거나 그 반대가 되지 않게.
- 새로 만들기만 막는다. 다시 만들기·고르기는 이미 만든 기기만 할 수 있고 기기당 횟수가 정해져 있어 비용 상한이 있다 — 예식 당일 잠가도 만드는 중이던 하객은 마칠 수 있다.
- 사진을 받기 전에 막는다. 하객 화면은 서버 메시지를 그대로 보여 준다.
- 하객에게 열 때, 예식 당일 닫을 때는 Vercel(`VITE_CHARACTER_CREATION`)과 Railway(`CHARACTER_CREATION`)를 같이 바꾼다. 실제 서버로 닫힌 상태에서 409 와 아무것도 저장되지 않음을 확인했다.
- 방명록 상태 `READ_ONLY`(`GUESTBOOK_CLOSED`, DB 값)는 예식 뒤 "마감" 용도로 따로 있다.

같은 기기에서 거의 동시에 두 번 보내면 둘 다 "아직 없음" 검사를 통과할 수 있다.
두 번째는 DB 의 unique 제약에 막혀 `DataIntegrityViolationException` 이 나고, 이를 "이미 만들었어요" 로 바꾼다 (코드 검사 + DB 제약의 이중 방어).

### 후보 선택: 조건부 UPDATE

```java
@Query("""
    update GuestCharacter c
    set c.imageKey = :imageKey, c.name = :name, c.dialogue = :dialogue, c.status = :to, c.updatedAt = :now
    where c.id = :id and c.status = :from
    """)
int choose(...);   // 반환값 = 실제로 바뀐 줄 수. 0 이면 거절 (409 NOT_CHOOSING)
```

흔한 방식인 "읽고 → 검사하고 → 쓰기" 는 동시 요청에 약하다.

```java
// ❌ 버튼을 연타하면 두 요청이 모두 ① 에서 CHOOSING 을 보고 둘 다 ② 를 실행한다 → 걷기 시트 작업이 2개
if (character.getStatus() == CHOOSING) {   // ①
    character.choose(...);                 // ②
    jobs.save(queue(SPRITE));
}
```

조건부 UPDATE 는 검사와 변경을 DB 가 한 문장으로 처리한다. 두 번째 요청이 실행될 때는 이미 `PENDING_SPRITE` 라
WHERE 가 맞지 않아 0 줄이 바뀌고, 작업은 하나만 생긴다.

(예전에는 "다시 만들기 1회" 도 같은 방식이었는데, 기능을 빼면서 `regen_count` 컬럼과 API 를 지웠다.)

### 실패 후 다시 만들기: retry()

```java
if (character.retriesLeft() == 0) throw conflict("NO_RETRIES_LEFT", ...);           // 기기당 5번
boolean spriteStage = character.getImageKey() != null;                              // 후보를 이미 골랐나
if (!spriteStage && !newPhoto && character.getPhotoKey() == null)
    throw badRequest("PHOTO_REQUIRED", ...);                                        // 거절된 사진은 지워져 있다
characters.startRetry(id, to, MAX_RETRIES, now);                                    // 조건부 UPDATE (연타 방지)
if (newPhoto) { candidates.deleteRound(...); storage.put(새 사진); ... }             // 다른 사진이면 처음부터
jobs.save(queue(id, spriteStage ? SPRITE : CANDIDATES));
```

- **걷기 시트 단계 실패**: 고른 후보가 있으니 걷기 시트만 다시 만든다. 사진은 쓰지 않는다.
- **후보 단계, 같은 사진**: 이미 저장된 후보 칸은 그대로 두고 빠진 칸만 만든다 (아래 처리기 참고).
- **후보 단계, 새 사진**: 이전 사진의 후보와 섞이면 안 되니 후보를 지우고 처음부터 만든다.
- 횟수 검사(`retry_count < 2`)와 상태 검사(`FAILED`)를 UPDATE 의 WHERE 에 넣어, 두 요청이 동시에 와도 하나만 성공한다.
- **`AI_UNAVAILABLE` 로 실패했으면 횟수를 세지 않는다** (`startRetryWithoutCount`): 횟수를 검사하지도 올리지도 않고, 대신 WHERE 에 실패 이유를 넣어 다른 이유로 실패한 캐릭터가 이 길로 횟수를 피해 가지 못하게 했다.
  2026-12-07 개발 중 실제로 크레딧이 떨어졌을 때, 402 를 일시 오류로 보고 작업마다 3번 재시도했고 하객이 "다시 시도" 를 누를 때마다 5번 중 1번씩 깎였다. 예식 날 이러면 하객들이 기회를 다 쓰고 "신랑·신부에게 문의" 까지 간다.
  실제로 두 번 동시에 보내 200 / 409 를 확인했다.
- `@Modifying(clearAutomatically = true)`: UPDATE 쿼리는 JPA 가 메모리에 들고 있는 엔티티를 바꾸지 않는다.
  이 옵션으로 메모리를 비워서, 바로 뒤에 같은 캐릭터를 다시 읽으면 DB 의 새 값을 보게 한다.

### 응답 DTO

엔티티를 그대로 내보내지 않고 `CharacterResponse`, `MyCharacterResponse` record 로 바꾼다.

- `deviceId` 처럼 밖으로 나가면 안 되는 값이 있다.
- DB 구조가 바뀌어도 API 응답 모양을 유지할 수 있다.
- 상태를 `"choosing"` 처럼 소문자로, 저장소 키를 브라우저가 쓸 주소(`/files/...`)로 바꾼다.
- 실패하면 `failureReason`(`photo_rejected` | `service_error`)과 `retriesLeft`(남은 다시 만들기 횟수)를 같이 준다.
- 내 캐릭터 응답(`MyCharacterResponse`)은 `deleted`(관리자가 삭제함)와 `hasPhoto`(다시 쓸 원본 사진이 남았는지)도 준다.
  실패 후 1시간이 지나 사진이 지워졌으면(`FailedPhotoCleanup`) 하객 화면이 처음부터 "사진을 다시 골라 주세요" 를 보여 준다 — 예전에는 "다시 시도하기" 를 눌러야 그제야 `PHOTO_REQUIRED` 가 떴다.

---

## 8. 이미지 생성 대기열: generation/

### 왜 대기열인가

```
요청 처리 중에 바로 AI 호출 ❌            대기열 ✅
하객: 업로드 ─┐                           하객: 업로드 → 즉시 "생성 중" 응답
            │ 30초 대기 (끊기면 실패)      워커: 뒤에서 작업을 꺼내 AI 호출
            ▼ 응답                       하객 화면: 2초마다 상태 확인
```

- 하객 요청을 오래 붙잡지 않는다.
- 동시에 몰려도 작업이 줄을 서서 처리되고, "앞에 3명" 같은 순번을 보여줄 수 있다.
- 실패하면 자동으로 재시도할 수 있다.

### 워커: GenerationWorker

```java
@Scheduled(fixedDelayString = "${app.generation.worker-delay}")   // 이전 실행이 끝나고 2초 뒤 또 실행
public void poll() {
    // ① 짧은 트랜잭션: 작업 하나를 꺼내 RUNNING 표시
    GenerationJob job = tx.execute(status -> jobs.lockNextQueued().map(j -> { j.start(); return j; }).orElse(null));
    if (job == null) return;
    try {
        // ② 트랜잭션 밖: 오래 걸리는 AI 호출
        switch (job.getType()) {
            case CANDIDATES -> processor.generateCandidates(job.getCharacterId());
            case SPRITE -> processor.generateSpriteSheet(job.getCharacterId());
        }
        // ③ 짧은 트랜잭션: 완료 표시
        tx.executeWithoutResult(status -> jobs.findById(job.getId()).ifPresent(GenerationJob::finish));
    } catch (RuntimeException e) {
        // 사진 거절(PhotoRejectedException), AI 사용 불가(AiUnavailableException: 크레딧 소진 등): 재시도해도 결과가 같아서 바로 FAILED
        // 그 밖의 오류: 시도 횟수가 남았으면 다시 QUEUED, 3번 다 실패하면 FAILED
        // 포기하면 processor.giveUp(캐릭터, PHOTO_REJECTED | SERVICE_ERROR)
    }
}
```

**동시에 3개까지 (`CONCURRENCY`)**: 워커는 빈자리(세마포어)만큼 작업을 꺼내 가상 스레드에서 처리하고 바로 돌아온다. 끝나면(성공·실패 모두) 자리를 돌려준다.
하나씩만 하면 식장에서 여러 명이 동시에 만들 때 뒷사람이 앞사람들을 다 기다리고(한 작업 약 30초), 무제한이면 2K 그림 처리 메모리(작업당 100~200MB)로 서버가 버티지 못한다.
Gemini 요청 한도(429)에 걸려도 기존 재시도(3번)가 받는다. 자리 수는 서버 한 대 기준이다 (여러 대로 늘리면 서버마다 3개).

**자리가 다 차면 새 하객을 받지 않는다**: 대기 + 처리 중 작업이 `CONCURRENCY` 이상이면 `CharacterService.busy()`.
하객 화면은 만들기 창을 열기 전에 `GET /api/characters/capacity` 로 묻고, 차 있으면 창 대신 "다른 하객이 먼저 캐릭터를 만들고 있어요" 안내를 띄운다.
창을 미리 열어 둔 사람이 그 사이 사진을 보내도 `create()` 가 409 `GENERATION_BUSY` 로 막는다 (사진을 저장하기 전). 이미 만들고 있는 하객의 걷기 시트·다시 시도는 막지 않는다.

**트랜잭션을 셋으로 나눈 이유**: 트랜잭션 안에서 30초짜리 AI 호출을 하면 그동안 DB 연결과 잠금을 계속 붙잡는다.
Supabase 무료 플랜은 연결 수가 적어(설정상 최대 5개) 금방 막힌다. DB 작업만 짧게 끊고 오래 걸리는 일은 밖에서 한다.

### 작업 꺼내기: SKIP LOCKED

```sql
select * from generation_job
where status = 'QUEUED'
order by created_at
limit 1
for update skip locked
```

- `for update`: 꺼낸 줄을 잠근다.
- `skip locked`: 다른 워커가 잠근 줄은 기다리지 않고 건너뛴다.

서버를 여러 대로 늘려도 같은 작업을 두 번 가져가지 않는다. PostgreSQL 로 작업 대기열을 만들 때 쓰는 표준적인 방법이다.

### 멈춘 작업 복구: StaleJobRecovery

워커는 작업을 RUNNING 으로 바꾼 뒤 AI 를 호출한다. 그 사이 서버가 꺼지면(배포, 재시작, 장애) 작업이 RUNNING 으로 남고,
워커는 QUEUED 만 꺼내므로 아무도 다시 처리하지 않는다. 하객 화면은 "생성 중" 에서 영원히 멈춘다.

`StaleJobRecovery` 가 서버 시작 직후 한 번, 그 뒤 1분마다(`stale-check-interval`)
**시작한 지 10분(`stale-after`)이 넘었는데 아직 RUNNING** 인 작업을 찾아 실패 1회로 처리한다.

```java
List<GenerationJob> stale = jobs.lockStaleRunning(startedBefore);   // for update skip locked
for (GenerationJob job : stale) job.recoverStale();                 // = fail("처리 중 서버가 중단되어 다시 시도합니다")
// 재시도 횟수(MAX_ATTEMPTS = 3)가 남았으면 QUEUED → 워커가 다시 처리
// 다 썼으면 FAILED → 캐릭터도 FAILED 로 바꿔 하객 화면이 "실패" 를 보여 준다
```

- **기존 재시도 규칙을 그대로 쓴다.** `start()` 에서 이미 시도 횟수를 올리므로, 처리할 때마다 서버를 죽이는 작업이 있어도 결국 FAILED 로 끝난다(무한 반복 방지).
  최대 시도 횟수는 `GenerationJob.MAX_ATTEMPTS` 한곳에서 워커와 복구가 같이 쓴다.
- **`stale-after` 는 정상 처리 시간보다 넉넉히 길어야 한다.** 짧으면 아직 처리 중인 작업을 다시 대기열에 넣어 같은 작업이 두 번 처리된다(AI 비용도 두 번).
  Gemini 타임아웃이 180초(걷기 2K)이고 후보는 비율이 틀리면 한 칸에 두 번까지 부르므로 10분으로 잡았다. 더 오래 걸리는 단계를 붙이면 다시 확인해야 한다.
- 서버가 여러 대여도 `skip locked` 로 같은 작업을 두 곳에서 복구하지 않는다.
- 실제 DB 에서 "1시간 전에 시작해서 멈춘 작업" 을 넣고 서버를 재시작해 확인했다:
  시도 1회차 → QUEUED 로 복구 후 워커가 다시 처리해 DONE, 시도 3회차 → FAILED + 캐릭터 FAILED.

### 처리기: CharacterGenerationProcessor

**돈 아끼기가 핵심이다.** 후보는 칸(slot)마다 따로 만들고, 성공한 장은 다른 칸의 실패와 상관없이 바로 저장한다.

```java
Set<Integer> done = savedSlots(characterId);                       // 이미 저장된 칸 (재시도라면 일부가 있다)
List<Integer> missing = 0~3 중 done 에 없는 칸;
for (slot : missing) runAsync(() -> createCandidate(slot), generationExecutor);   // 빠진 칸만 동시에
//   createCandidate: AI 1장 → 후처리 → 머리 비율 검사(틀리면 한 번 더) → 후보 + AI 원본 저장 → 짧은 트랜잭션으로 후보 1줄 저장

if (실패 없음 || (실패가 모두 거절 && 저장된 장 > 0)) candidatesReady();  // → CHOOSING, 원본 사진 삭제
else if (모두 거절) throw new PhotoRejectedException(...);                // 워커: 재시도 없이 FAILED
else throw new IllegalStateException(...);                               // 워커: 재시도 → 빠진 칸만 다시
```

| 상황 | 결과 | 드는 비용 |
|---|---|---|
| 4장 모두 성공 | CHOOSING | 4장 |
| 1장이 시간 초과 | 3장 저장, 재시도 때 1장만 다시 | 4장 + 1장 |
| 1장만 거절 | 다시 하지 않고 3장으로 CHOOSING | 4장 |
| 4장 모두 거절 | 바로 FAILED (PHOTO_REJECTED), 재시도 없음 | 4장 |
| 재시도 3번 다 실패했지만 1장이라도 있음 | `giveUp` 이 CHOOSING 으로 보냄 | — |

예전에는 4장을 한 번에 받아 1장만 실패해도 4장을 버리고 다시 만들었다. 하객 300명이면 차이가 쌓인다.

**캐릭터는 1장**: 예전엔 후보 4장 중에 고르게 했는데, 고르는 단계를 없애고 1장만 만든다 (`CandidateGenerator.CANDIDATE_COUNT = 1`).
2장 중 고르기도 만들어 봤지만 1장으로 고정하기로 하고 코드를 지웠다 (2026-12-11 사용자 결정).
칸 구조와 응답(`candidates` 목록, `choose`)은 그대로 둬서 처리기·API 는 바뀌지 않았고, 하객 화면이 만들어진 1장으로 바로 이름·메시지 입력을 보여 준다.
위 비용 표는 4장일 때 만든 것이고, 지금은 하객 1명에 후보 1장(+ 비율·방향이 틀리면 1장)이다.

**머리 비율 검사**: 후처리한 후보의 머리 폭(키의 위 30% 안에서 가장 넓은 폭) / 키가 0.40~0.46(`ImagePostProcessor.headRatioOk`)를 벗어나면
비율이 틀린 그림으로 보고 **한 번** 다시 만든다. 기준은 새 신랑 그림(같은 방법으로 재면 0.42)이다 — 2026-12-08 에 하객 머리를 새 신랑·신부 비율에 맞추기로 했다.
예전에는 옛 신랑·신부에 맞춰 0.44~0.52(목표 0.48)였는데, 프롬프트만 바꾸고 이 범위를 두면 신랑 크기로 잘 나온 하객(0.42)을 매번 틀렸다고 보고
한 장 더 만들고(비용 두 배) 머리가 큰 쪽을 골랐을 것이다. 전신 거울 셀카처럼 길쭉한 그림(0.39)은 여전히 틀린 것으로 본다.
범위 안이면 후처리가 머리를 0.42 로 맞추므로(아래 후처리 4-1) 이 검사는 사실상 "크게 틀려서 고칠 수 없는 그림" 을 거르는 일을 한다. 다시 만들어도 틀리면 목표(0.42)에 가까운 쪽을 쓰고, 다시 만들다 실패하면 처음 것을 쓴다 —
최대 2장으로 비용 상한이 정해져 있다. 하객이 고를 수 없으니 이 검사가 품질의 마지막 문이다.

**얼굴 방향 검사 (`FaceDirection`)**: 후보는 왼쪽을 봐야 한다(몸통·포즈 템플릿이 왼쪽). 2026-12-10 운영에서 얼굴·몸은 오른쪽, 발만 왼쪽인 하객이 나왔다 —
사진 속 사람이 오른쪽을 보고 있어 AI 가 얼굴은 사진, 발은 템플릿을 따랐다. 얼굴 피부의 가운데가 머리 가운데에서 치우친 정도(머리 폭 비율)로 방향을 잰다:
실제 하객 11명이 왼쪽 -0.06~-0.11, 오른쪽 +0.09 로 또렷이 갈렸다 (±0.03 안이거나 얼굴을 못 찾으면 판단하지 않는다).
오른쪽을 보면 **사진을 좌우로 뒤집어** 한 번 다시 만들고(사람도 왼쪽을 보게 되어 템플릿과 맞는다), 그래도 오른쪽이면 그림을 통째로 뒤집는다. 머리 비율 검사와 합쳐 최대 2장은 그대로다.
뒤집은 사진으로 만들면 가르마·가방 같은 한쪽짜리 특징은 사진과 좌우가 바뀐다.

**AI 원본 보관**: 후보마다 192px 로 줄이기 전의 AI 원본(1024px JPEG)을 `private/…/candidates/0-{slot}-{무작위}-source` 에 같이 저장한다 (비공개, 9장).
걷기 시트를 만들 때 이 원본을 AI 에 보낸다 — 192px 후보를 보내면 도트가 흐린 그림을 보고 그려서 걷기도 흐렸다.
DB 칸을 늘리지 않으려고 후보 키에서 이름 규칙(확장자 → `-source`, `CharacterGenerationProcessor.sourceKey`)으로 찾고, 이 기능 전에 만든 후보처럼 원본이 없으면 후보 그림을 보낸다.
확장자는 따지지 않고 앞에 `private/` 를 붙인다 — 후보 `characters/x/candidates/0-0-ab12cd34.webp` → 원본 `private/characters/x/candidates/0-0-ab12cd34-source` (5월 1일 정리도 같은 함수로 원본을 지운다).
사진이 아니라 AI 가 그린 캐릭터라 원본 사진처럼 지우지 않는다.

**원본 사진은 다시 시도에 필요한 동안만 둔다** (개인정보).

| 시점 | 원본 사진 |
|---|---|
| 업로드 | `private/characters/{id}/photo.jpg` 에 저장 (`photo_key`, 비공개) |
| 후보가 준비됨 (CHOOSING) | **삭제.** 걷기 시트는 고른 후보(의 AI 원본)로 만들어서 사진이 필요 없다 |
| 사진 거절로 실패 | **삭제.** 같은 사진은 다시 쓸 일이 없다 |
| 일시적 오류로 실패 | 남김. 같은 사진으로 다시 시도할 수 있게 — 단 **1시간**(`FailedPhotoCleanup.KEEP`)이 지나면 10분마다 도는 정리 작업이 지운다. 그 뒤 다시 시도하면 `PHOTO_REQUIRED` 로 사진을 다시 고른다 |
| 새 사진으로 다시 만들기 | 이전 사진 삭제, 새 사진 저장 |

파일 삭제는 DB 트랜잭션이 끝난 뒤에 한다. 트랜잭션이 롤백됐는데 파일만 지워지면 되돌릴 수 없기 때문이다.

**사진이 로그·오류 기록에 남지 않게**: Gemini 에는 사진을 Base64 로 보내는데, 실패했을 때 오류 객체를 통째로 로그에 찍으면
(RestClient 의 오류 메시지에는 응답 본문 앞부분이 붙는다) 그 안에 섞여 온 사진 데이터가 로그와 `generation_job.error` 에 남을 수 있다.
- 워커는 오류 객체 대신 `ErrorSummary.of(e)` 만 남긴다: 오류 종류, HTTP 상태, 메시지(원인까지)에서 100자 넘게 이어진 Base64 덩어리를 `[Base64 생략]` 으로 지우고 300자로 자른다.
- `application.yml` 의 `logging.level` 로 HTTP 클라이언트·메시지 변환기(`org.springframework.web`, `org.springframework.http` 등)를 INFO 로 고정한다.
  DEBUG 에서는 요청 본문을 찍을 수 있어서, 누가 전체 로그 수준을 DEBUG 로 올려도 이 둘은 올라가지 않게 (더 구체적인 설정이 이긴다).
- 우리 코드는 요청 본문을 직접 로그에 쓰지 않는다. 업로드 요청도 스프링 기본값(`spring.mvc.log-request-details: false`)이라 본문이 찍히지 않는다.

### 생성기: 인터페이스로 갈아끼우기

```java
public interface CandidateGenerator {        // 1단계: 사진 → 후보 1장 (처리기가 칸마다 부른다)
    byte[] generateCandidate(byte[] photo, String photoMimeType, int slot);   // 거절이면 PhotoRejectedException
}
public interface SpriteSheetGenerator {      // 2단계: 고른 캐릭터(AI 원본) → 걷기 포즈 6개 한 장 (3열 x 2행)
    byte[] generateSpriteSheet(byte[] character);   // 12칸 시트로 늘어놓기는 ImagePostProcessor.spriteSheet
}
```

처리기는 인터페이스만 안다. `GenerationConfig` 가 `.env` 값으로 구현체를 골라 끼운다.

```java
@Bean
CandidateGenerator candidateGenerator(AppProperties props, RestClient.Builder restClientBuilder) {
    return switch (props.generation().candidates()) {
        case "fake" -> new FakeImageGenerator();
        case "gemini" -> new GeminiCandidateGenerator(...);
        default -> throw new IllegalStateException("알 수 없는 후보 생성기: " + ...);   // 오타는 서버 시작 시 바로 발견
    };
}
```

| 구현체 | 용도 |
|---|---|
| `FakeImageGenerator` | AI 없이 단색 사람 모양. 개발용, 비용 0. 두 단계 모두 가능 (걷기도 AI 처럼 마젠타 바탕 6포즈 한 장이라 같은 후처리를 탄다) |
| `GeminiCandidateGenerator` | Gemini 로 사진 → 닮은 캐릭터 후보 1장 |
| `GeminiSpriteSheetGenerator` | Gemini 로 고른 캐릭터 → 걷기 포즈 6개 한 장 |

두 Gemini 생성기는 요청·응답 처리를 `GeminiClient` 하나로 같이 쓴다. ComfyUI, PixelLab 등으로 바꿀 때 클래스 하나 추가 + 설정값 변경만 하면 되고, 워커, 처리기, API, 프론트는 손대지 않는다.

### Gemini 후보 생성기

- `POST https://generativelanguage.googleapis.com/v1beta/interactions`
- 헤더: `x-goog-api-key`(인증), `Api-Revision: 2026-05-20`(응답 형식을 이 버전으로 고정)
- 본문: `input` 에 프롬프트(text)와 그림들(image, base64), `response_format` 으로 JPEG 1:1 1K 요청 (요청·응답 처리는 `GeminiClient`)
- 응답: `steps[].content[]` 중 `type: "image"` 의 `data`(base64)를 꺼낸다.
  오류 없이 글만 오면(대부분 안전 정책 거절) `PhotoRejectedException` → 워커가 재시도하지 않는다.
  HTTP 오류(429, 5xx 등)는 그대로 올라가 재시도 대상이 된다.
- 한 번 호출에 1장. 4장을 동시에 보내는 일은 처리기가 `generationExecutor`(가상 스레드)로 한다.
  가상 스레드(Java 21)는 응답을 기다리는 동안 OS 스레드를 놓아줘서 "외부 API 대기" 작업에 적합하다.
- 프롬프트는 배경을 마젠타(#FF00FF)로 요청한다. 옷이나 머리색에 거의 쓰이지 않아 후처리에서 배경만 지우기 쉽다.
- **참고 그림 2장 (IMAGE 2, 3)**: 사진(IMAGE 1) 뒤에 `resources/generation/` 의 두 그림을 같이 보낸다 (둘 다 마젠타 바탕 384px, 정원 단상의 대기 그림 첫 칸에서 만듦).
  - `body-template.png` (IMAGE 2, **몸통 템플릿**): 신랑을 **좌우 반전**하고 **머리를 회색으로 비운** 것 (2026-12-08 부터 새 신랑 그림, 회색 머리 폭/키 0.42. 새 신랑은 예전과 반대쪽을 보고 있어 반전하지 않고 써야 예전 템플릿과 같은 방향이 된다). 프롬프트가 "이 몸에 사진 속 사람의 얼굴·머리·옷을 입힌다" 고 해서
    하객마다 머리 크기, 어깨 폭, 팔다리, 자세, 크기, 도트 굵기가 같아진다. 하객은 신랑과 반대(화면 왼쪽)를 보고 서야 해서 미리 뒤집어 보낸다 —
    AI 에게 "뒤집어 그려" 라고 하면 자주 틀린다.
  - `bride-style.png` (IMAGE 3, **그림체 참고**): 도트 크기, 외곽선, 머리·옷 명암만 (2026-12-08 부터 새 신부 그림, **얼굴은 회색으로 비움**).
    얼굴을 남겨 두었더니 "그리는 방식만 따라 하라" 고 해도 하객 4명이 모두 신부 얼굴(눈 모양·볼터치·미소)로 나왔다 — 남자 하객이 신랑 얼굴로 나왔던 것과 같은 일.
    피부색 픽셀 중 키의 위 40% 안을 행·열로 메워 회색(150,150,155)으로 칠했다 (머리카락·베일·티아라는 남김).
  - 두 그림의 턱시도·나비넥타이·가슴 꽃·드레스·베일·티아라·부케·얼굴·머리는 따라 하지 않게 하나씩 나열해 막는다.
  - **거쳐 온 길** (2026-12-04 실제 호출로 비교): ① 특징 없는 회색 옷 템플릿 + "굵은 도트, 16~24색, 2단 명암" → 템플릿처럼 밋밋하고 얼굴이 덜 닮았다.
    ② 신랑·신부를 그림체 참고로 → 세밀해졌지만 도트 굵기·방향·몸통이 사람마다 달랐다 (매끈한 일러스트처럼 나온 것도 있었다).
    ③ "참고보다 가늘게 그리지 말 것" + 좌우 반전 신랑을 몸통 템플릿으로 → 신랑·신부와 같은 게임 캐릭터처럼 맞았지만, **남자 하객이 신랑 얼굴**로 나왔다.
    ④ 템플릿의 얼굴을 회색으로 비우고, "얼굴과 머리는 IMAGE 1 에서만" 을 맨 앞 규칙(THE MOST IMPORTANT RULE)으로 → 사진 속 사람 얼굴로 나왔다.
    ⑤ 전신 거울 셀카에서 머리가 작고 몸이 긴 후보가 나와(머리 폭/키 0.39) "CHIBI PROPORTIONS — 머리 폭은 키의 약 45%, 사진 비율은 무시" 를 넣었다 → 0.47 (프롬프트 v7).
    ⑥ 같은 사진 4장 중 사용자가 1장(굵은 도트, 0.49)만 마음에 들어 했다 — 나머지는 머리가 작거나(0.43) 너무 크거나(0.54) 매끈한 일러스트 같았다.
    "THE TARGET LOOK"(키 약 48 블록, 한 블록 두께 외곽선, 재질마다 2~3 단색, 계단 모양 가장자리, 틀린 예)과 머리 크기 범위(45~50%, 머리 높이 40%,
    회색 머리보다 커지지 않게)를 넣었다 → 사진 4장 x 2번 = 8장 모두 굵은 도트, 머리 비율 0.44~0.49 (프롬프트 v8).
    ⑦ 사용자: "픽셀(도트) 느낌이 많이 안 난다" (2026-12-07). v8 에는 "재질마다 평면 2~3단" 과 "머리 여러 톤·옷 여러 명암·부드러운 셀 명암" 이 같이 있었고,
    블록 크기도 "키 48블록" 과 "폭의 1/64" 로 두 번 다르게 적혀 있었다. 부드러운 쪽 문장을 빼고 한 가지로 맞추고, 블록을 굵게(키 약 40블록), 캐릭터 전체 약 24색 이내,
    질감·노이즈·디더링 금지를 넣었다 (프롬프트 v9, **실제 호출로 아직 확인하지 않음**). 블록이 굵을수록 얼굴에 쓸 블록이 줄어 닮은 정도가 떨어질 수 있다.
    ⑧ 신랑·신부를 새 그림으로 바꿨다 (2026-12-08, 머리를 줄이고 외곽선을 검정으로). 새 신랑을 재 보니 머리 폭/키 0.42, 머리 높이(머리끝~턱)/키 0.38 —
    하객 지시(45~50%)와 몸통 템플릿의 회색 머리(0.45)가 더 커서 하객 머리가 신랑보다 컸다. 머리 크기를 "폭 40~44%, 높이 38%, 회색 머리보다 조금 작게" 로,
    외곽선을 "순수 검정 #000000, 얼굴·머리·팔·옷마다, 갈색·회색·남색 금지" 로 바꿨다 (프롬프트 v10, **실제 호출로 아직 확인하지 않음**).
    실제로 한 장 뽑아 보니 머리는 줄었지만(0.40) 블록이 아주 굵었다 — v9 의 "키 약 40블록, 참고보다 가늘게 그리지 말 것" 과 도트가 굵은 예전 참고 그림 탓이다.
    ⑨ 신랑·신부는 일부러 도트를 약하게 고친 그림이라 하객만 투박해 보였다. 참고 그림 두 장을 **새 신랑·신부로 다시 만들고**(같은 방법, 회색 머리는 목까지 = 키의 39%),
    블록 수·"더 굵게" 문장을 모두 빼고 "IMAGE 2, 3 과 같은 잔 도트, 더 크거나 투박하게 그리지 말 것" 으로 바꿨다. 회색 머리가 바로 새 신랑 크기라
    "회색 머리보다 조금 작게" 대신 "회색 머리와 같은 크기로" 쓴다 — 이미지 모델은 "조금 작게" 를 잘 안 따른다 (프롬프트 v11, **실제 호출로 아직 확인하지 않음**).
    걷기 프롬프트의 "같은 큰 블록, 굵은 외곽선" 도 "IMAGE 1 과 같은 도트 크기, 더 크지도 작지도 않게" 로 바꿨다.
    ⑩ v11 로 뽑아 보니 디자인은 좋았지만 **도트가 아예 안 보이는 매끈한 그림**이었다 ("잔 도트, 부드럽게" 만 쓴 탓).
    얼굴을 확대해 나란히 보면 굵기 순서가 v10(굵음) > 신랑·신부 > v11(매끈) 이라, 신랑·신부 정도를 숫자로 적었다:
    "도트가 또렷이 보이게, 키 약 64픽셀(v9 의 40블록보다 잘게), 가장자리는 작은 계단, 매끈하면 틀림" (프롬프트 v12).
    ⑪ v12 로 뽑은 하객들이 모두 **신부 얼굴**이었다. 신부 참고 그림의 얼굴을 회색으로 비우고, 얼굴 문장을 "큰 눈·속눈썹·볼터치·미소" 같은 공통 묘사에서
    "그리는 방식(눈 하이라이트·검정 외곽선)만 같게, 얼굴 폭·턱선·눈 모양·크기·눈 사이 거리·쌍꺼풀·눈썹·코·입·점은 사진, 볼터치는 사진에 있을 때만, 눈을 사진보다 크게 그리지 말 것" 으로 바꿨다
    (프롬프트 v13, **실제 호출로 아직 확인하지 않음**). 얼굴 참고가 없어서 얼굴 그림체가 하객마다 달라질 수 있다.
    ⑫ v13 으로 뽑은 하객 2명이 **못생기게** 나왔다 (사용자 확인: 눈이 작고 퀭하고, 이를 하나하나 그린 웃음). 닮게 하려고 넣은 "눈을 사진보다 크게 그리지 말 것,
    같은 귀여운 얼굴 금지, 볼터치는 사진에 있을 때만" 이 원인 — 작은 도트 얼굴에 실제 비율의 눈을 넣으면 초라해진다. 신부 얼굴은 계속 비워 두고, 얼굴 규칙을 둘로 나눴다:
    **예쁘게 그리는 법**(큰 눈·속눈썹·볼터치·작은 코·잔주름 없음)은 모두 같게, **누구인지**는 머리모양·눈썹·눈꼬리·쌍꺼풀·얼굴형·안경·점으로. 무표정은 옅은 미소로, 이는 흰 모양 하나로
    (프롬프트 v14, 호출해 보기 전에 ⑬ 으로 바꿈).
    ⑬ 사용자: "눈이 다 너무 크게 나올까 걱정, 사진과 닮은 느낌이면 좋겠다, 피부는 밝게, 피부색도 닮는 요소로". 눈 높이를 얼굴 높이의 **15~22%** 범위로 두고 사진 속 눈 크기를 따르게 했다
    (작은 눈 15%, 보통 18%, 아주 큰 눈 22%). 피부는 모두 사진보다 한 단계 밝게 하되 하얀 사람과 그을린 사람의 차이는 남긴다. 후처리의 피부 밝히기(0.18)는 그대로다
    (프롬프트 v15, **실제 호출로 아직 확인하지 않음**).
    도트가 흐려지는 다른 원인은 후처리다: 1024px 그림을 192px 로 부드럽게 줄이면 블록이 약 4px 이 되고 경계가 흐려진다 (진짜 도트로 줄이기·도트 격자 맞추기는 얼굴이 깨지거나 화질이 나빠져 버렸다).
  - 순서가 바뀌면 역할이 뒤집히므로 테스트가 `input[1]` = 사진, `input[2]` = 몸통, `input[3]` = 그림체를 확인한다. 참고 그림이 없으면 서버가 시작하지 않는다.
- **사진에서 가져오는 것**: 표정(모두 같은 미소가 되지 않게 사진 속 표정 그대로), 머리, 얼굴 특징, 옷 종류·색·무늬, 액세서리.
  **글자·숫자·로고는 어디에도 그리지 않는다** (브랜드 티셔츠의 글자가 그대로 나왔었다). 앉았거나 잘린 사진도 템플릿 자세로 서 있게, 없는 부분은 지어낸다.
  여러 명이면 가운데 가장 잘 보이는 한 명만, 휴대폰 화면 캡처의 아이콘·쪽 번호는 무시.
- **피부**는 프롬프트로 "밝게, `#FDE4D2`" 를 줘도 거의 따르지 않아 후처리에서 밝힌다 (아래 6).
- 결과는 **JPEG** 로 받는다. 처음엔 배경 제거가 쉬운 PNG 를 요청했는데, 실제 API 는 `response_format.mime_type` 으로 `image/jpeg` 만 받는다
  (`image/png` 은 400 `invalid_request` — 가짜 서버 테스트로는 알 수 없었고 2026-12-04 첫 실제 호출에서 드러났다. 그대로 배포했으면 모든 후보가 3번 재시도 끝에 실패했다).
  JPEG 얼룩이 낀 마젠타도 후처리의 색 거리 허용치로 지워진다 (실제 결과로 확인, 다리 사이 갇힌 틈에 마젠타 몇 픽셀이 남는 것은 알려진 약점).

### Gemini 걷기 생성기 (GeminiSpriteSheetGenerator)

- 보내는 것: 고른 후보의 AI 원본(IMAGE 1, 파일 앞부분으로 JPEG/PNG 를 알아냄) + 포즈 템플릿 `walk-poses.png`(IMAGE 2: 얼굴 없는 회색 몸 6개, 3열 x 2행, 960x640).
- 받는 것: **6포즈를 한 장에** (3:2, **2K**). 첫 칸은 정지 자세, 나머지는 걷는 포즈. 12칸 배치는 후처리가 한다(아래 7).
  - 한 장에 같이 그리는 이유: 칸마다 따로 부르면 칸마다 다른 사람처럼 나온다. 한 장 안에서는 얼굴·옷·크기가 비슷하게 유지된다.
  - 12칸이 아니라 6포즈만 그리는 이유: 같은 포즈를 여러 칸에 쓰는데(배치표), AI 가 같은 포즈를 두 번 그리면 미세하게 달라 떨려 보인다.
  - 2K 인 이유: 1K 한 장에 6명이면 한 명이 370px 남짓이라 192px 로 줄이면 후보보다 도트가 흐렸다. 2K 는 한 명이 740px 남짓.
- **상체는 고정, 다리만 움직인다** (v12, 2026-12-11, 운영 하객 2명의 그림으로 실제 호출해 확인): 운영 하객의 걷기 시트를 재 보니 칸이 바뀔 때마다 상체 그림의 절반이 달라져(팔·몸통 기울기·옷 주름) 걸을 때 어수선했고, 손에 든 겉옷이 빠지기도 했다.
  - **포즈 템플릿의 상체를 6칸 모두 같게** 바꿨다 (`tools/character-art/walk_poses.py`, 테스트가 픽셀로 확인). AI 는 글보다 같이 보낸 그림을 따라서, 템플릿의 팔이 칸마다 다르면 글로 고정하라고 해도 흔들린다.
  - **실제 결과**: 팔·손 위치는 6칸이 거의 같아졌고 원피스도 치마로 남았다. 하지만 아랫줄 칸의 머리가 6~10% 크게 그려지고 옷 주름도 조금씩 달라서, 프롬프트만으로는 재생할 때 상체가 여전히 흔들렸다 → 나머지는 후처리(`UpperBodyLock`, 아래 7)가 맞춘다.
  - **치마는 치마로**: 템플릿이 바지라서 긴 원피스가 바지처럼 갈라졌다 → 템플릿의 바지는 발 위치만 알려 주는 것이라고 하고, 치마는 한 장의 천으로 두고 밑단만 조금 흔들리게 한다.
- 프롬프트에서 못 박는 것: 얼굴·머리는 IMAGE 1 그대로, 첫 칸은 IMAGE 1 그대로(정지), **상체(머리~허리) 크기는 모든 칸 같게**(칸마다 몸통 길이가 달라 걸을 때 상체가 커졌다 작아졌다 했다),
  **IMAGE 1 과 같은 도트 크기와 검정 외곽선**(더 굵게도 더 잘게도 아니게), 템플릿과 같은 방향(왼쪽), 마젠타 배경.
  **머리와 몸을 같은 방향으로 (ONE DIRECTION)**: 실제 시트(2026-12-08)에서 머리는 6칸 모두 같은 쪽인데 몸통(지퍼·소매 줄무늬·어깨)만 칸마다 반대로 돌아가 있었다.
  후처리의 방향 맞추기는 칸을 통째로 뒤집으므로 머리와 몸이 서로 다른 칸은 고칠 수 없다(뒤집으면 머리가 틀린다) — 그래서 AI 가 처음부터
  "모든 칸에서 머리·몸·발을 1번 칸처럼 왼쪽으로, 한쪽에만 있는 무늬(줄무늬·주머니·지퍼·가방끈·포니테일)는 모든 칸에서 같은 자리" 로 그리게 했다 (**실제 호출로 아직 확인하지 않음**).
- **402·401·403 은 `AiUnavailableException`** (`GeminiClient.onStatus`): 크레딧 소진·키·권한 문제는 다시 해도 소용없어서 워커가 재시도하지 않고 `AI_UNAVAILABLE` 로 실패시킨다.
  `AiHealth` 가 이 상태를 기억해 관리자 현황(`aiProblem`)에 "AI 크레딧이 떨어졌어요…" 경고를 띄우고, 생성이 한 번이라도 성공하면 내린다 (서버 메모리, 처음 알게 된 시각 유지). 429(요청 몰림)는 잠시 뒤 풀리는 경우가 많아 지금처럼 재시도한다.
- 응답에 그림이 없으면 `IllegalStateException` — 후보와 달리 사진이 아니라 우리가 만든 캐릭터를 보내서 거절될 이유가 적다. 일시적 실패로 보고 워커가 다시 시도한다.
- 포즈 템플릿은 사용자가 예시 걸음을 보며 고른 포즈로, 우리 캐릭터를 AI 로 그린 결과를 회색 실루엣으로 만든 것이다 (예시 사이트 그림은 쓰지 않는다. 만드는 법은 `tools/character-art/README.md`).

**요금**: 이 프로젝트는 선불 크레딧 방식. Nano Banana 2.1 기준 1K 이미지 1장 약 $0.0336 (비율이 틀리면 한 장 더).
걷기 2K 1장은 출력 토큰이 1K 의 약 1.2배라 약 $0.05 로 본다 (정확한 값은 충전 내역으로 확인). 하객 1명 약 $0.09 (후보 1장 + 걷기 1장.).
이미지 모델은 무료 사용량이 없다. AI Studio 웹 화면에서도 Nano Banana 2.1 은 구독하거나 API 키(선불 크레딧)를 연결해야 쓸 수 있다
("Link your API key" 로 우리 키를 연결하면 웹에서 만든 그림도 같은 크레딧에서 빠진다).

### 후처리: ImagePostProcessor

AI 결과(1024px, 마젠타 배경)를 하객 화면이 쓰는 **192x192, 투명 배경, 발이 바닥** 형식으로 맞춘다.

**왜 192px 인가 (64px 진짜 도트를 버린 이유)**: Gemini 의 "픽셀 아트" 는 진짜 작은 도트가 아니라 1024px 그림이다.
큰 네모(약 16px)로 도트를 흉내 내지만 얼굴 같은 곳은 더 잘게 그린다. 이걸 64px 진짜 도트로 줄이면(최근접 축소, 칸 찾아 복원 모두 시도)
한 칸짜리 입과 눈 하이라이트가 사라지거나 단순해져 **AI 그림과 다른 얼굴**이 됐다.
하객 화면은 캐릭터를 약 66px(화면 폭 17%)로 그리고 휴대폰 화면 밀도가 2~3배라 실제로는 130~200픽셀이 보인다.
그래서 그 크기(192px)로 **부드럽게 줄여** AI 그림이 그대로 작아진 모습으로 만든다.
실제 하객 화면에 128px 과 192px 을 띄워 비교했고, 3배 밀도 화면을 고려해 192px 로 정했다.

1. **배경 지우기 (flood fill)**: 테두리에서 시작해 배경색과 비슷한(RGB 거리 90 이내) 이웃 픽셀로 번지며 투명하게 만든다.
   테두리와 이어진 영역만 지우므로, 외곽선에 막힌 캐릭터 안쪽(분홍 옷 등)은 남는다.
   배경이 이미 투명이면 색은 비교하지 않는다 (투명 픽셀의 RGB 는 보통 검정이라 어두운 외곽선까지 지워지는 버그가 있었다).
2. **갇힌 배경 지우기**: 테두리와 이어지지 않은 배경(팔과 몸 사이, 머리카락과 어깨 사이)은 배경색과 아주 가까운 색(거리 60 이내)만 따로 지운다.
   거리를 90 보다 좁게 잡아 분홍 옷(핫핑크는 마젠타와 거리 약 130)은 남긴다. 예전에는 갇힌 배경이 마젠타 점으로 남았다.
   **3 보다 먼저 한다**: 그래야 3 이 갇힌 틈의 둘레도 가장자리로 보고 보라 줄을 지운다 (순서가 반대일 때 실제 후보의 머리카락과 팔 사이에 보라 줄이 남았다).
3. **마젠타 번짐 빼기 (despill)**: AI 와 JPG 압축은 캐릭터 가장자리를 배경과 섞어 칠한다(흰 베일 둘레 → 연보라, 외곽선 둘레 → 보라).
   배경과 멀어서 1, 2 에서 안 지워지고 보라색 테두리로 남는다. 배경과 맞닿은 가장자리 3px 안(대각선 포함 8방향으로 넓힌다 — 상하좌우만이면 모서리에 보라 점이 남았다)에서 "빨강≈파랑 > 초록" 인 픽셀만,
   물든 양(min(빨강, 파랑) - 초록)만큼 빨강·파랑을 빼고 그만큼 투명하게 한다. 연보라는 흰색 쪽으로, 보라 외곽선은 검정으로 돌아가고
   가장자리가 살짝 투명해져 자연스럽게 녹아든다. 핫핑크처럼 빨강과 파랑 차이가 큰 진짜 분홍은 건드리지 않는다.
   실제 신랑·신부 그림에서 눈에 띄는 보라 픽셀이 0 이 되는 것을 확인했다.
4. **캐릭터 영역만 자르기**: 투명하지 않은 픽셀을 감싸는 최소 사각형.
4-1. **머리 크기 맞추기 (`HeadNormalizer`, 후보만)**: 프롬프트로 비율을 숫자로 줘도 AI 는 하객마다 머리 폭/키를 0.40 ~ 0.44 로 그렸다(2026-12-08, 4명) —
   정원에 나란히 서면 머리통 크기가 제각각으로 보인다. 그래서 신랑 머리를 줄일 때처럼 그림을 직접 고친다.
   - 목(키의 30~50% 사이 가장 좁은 줄) 위만 가로·세로 같은 배율로 키우거나 줄여 머리 폭/키를 정확히 0.42(신랑)로. 몸·옷·다리는 그대로, 기준점은 목 가운데.
     배율은 s = 목표·(키 - 목 높이) / (머리 폭 - 목표·목 높이) — 머리를 키우면 키도 같이 커지는 것까지 넣어 푼 값이다.
   - 목 아래 키의 8% 띠에서 가로 배율을 s 에서 1 로 서서히 바꾼다. 어깨 밑으로 내려온 긴 머리가 목 줄에서 계단처럼 끊기지 않게 (실제 긴 머리 하객으로 확인).
   - 192px 로 줄이기 전 큰 그림(약 1024px)에서 한다 — 작은 그림에서 늘리면 더 흐려진다. 섞을 때는 투명도를 곱한 값으로(가장자리 검은 테두리 방지).
   - 비율이 범위(0.40~0.46) 밖이면 고치지 않는다. 크게 틀린 그림을 억지로 늘리면 일그러지고, 그대로 두면 처리기가 비율을 보고 한 장 더 만든다.
   - 실제 하객 4명에 적용: 0.401 → 0.422, 0.438 → 0.426, 0.417 은 이미 가까워 그대로.
5. **192px 바닥 정렬**: 하객 화면은 발 위치를 기준점으로 그린다. 비율 유지, 이미 작으면 키우지 않는다.
   - **줄일 때는 부드럽게**: 주변 픽셀을 섞어야 가는 선과 한 칸짜리 입이 사라지지 않는다. 1024 → 192 를 한 번에 줄이면
     쌍선형 보간도 픽셀을 건너뛰어 거칠어지므로, 절반씩 여러 번 줄인 뒤 마지막에 목표 크기로 맞춘다.
   - **투명도를 곱한 형식(ARGB_PRE)으로 섞는다**: 그냥 섞으면 투명 픽셀의 색(검정)이 섞여 외곽에 검은 테두리가 생긴다.
   - **키울 때는 최근접**: 가짜 생성기 같은 작은 도트가 흐려지지 않게.
6. **피부 살짝 밝히기 (`brightenSkin`, 후보만)**: AI 는 사진의 그늘·조명 때문에 피부를 신랑·신부보다 어둡고 노랗게 그린다(후보들 `#FAD3B4` 안팎, 신부 `#FDE6D5`).
   피부색 범위(주황 계열 색상 0.02~0.11, 채도 0.12~0.45, 밝기 0.55 이상, 빨강 > 초록 > 파랑)의 픽셀만 흰색 쪽으로 `SKIN_LIGHTEN`(0.18)만큼, 빨강은 절반만 올려 노란기를 뺀다.
   0.45 는 너무 하얗고 0.28 도 하얘서 0.18. 머리카락·파랑·흰 옷은 그대로, 베이지 옷이나 금발은 피부와 색이 겹쳐 같이 살짝 밝아질 수 있다.
   걷기 시트도 한 번 밝힌다 — 걷기는 밝히기 전의 AI 원본을 보고 그려서, 고른 후보와 피부색을 맞추려면 한 번 밝혀야 한다.
7. **걷기 시트 (`spriteSheet` → `WalkSheetAssembler`)**: AI 6포즈 한 장 → 하객 화면용 12칸 시트(4열 x 3행, 칸마다 192px, **오른쪽 보기**).
   - 배경 지우기(1~3) 뒤에 **남은 보라 한 번 더**: 배경과 거리가 멀어(> 60) 2 에 안 걸린 작은 보라 덩어리(그림 넓이의 0.04% 이하, 머리카락 사이 틈)를 지우고,
     그 둘레에 번짐 빼기를 다시, 가장자리 6px 안의 어두운 보라(외곽선이 물든 것)는 색만 검정 쪽으로 되돌린다. 6명을 한 장에 그려 틈이 많고 2K 라 번짐 폭도 넓어서다.
     단, **정지 그림에 보라색이 2% 넘게 있으면(보라 옷·머리) 이 단계를 건너뛴다** (`wearsPurple`). 보라 앞치마의 색(117,47,100)이 지우는 기준에 딱 걸려
     화질 얼룩 따라 걷는 칸에서만 구멍이 숭숭 뚫린 하객이 있었다 (2026-12-11 운영, 그 하객 18% / 다른 하객 10명 0%).
   - **칸 나누기**: 균등하게 자르지 않고 캐릭터 사이의 빈 배경을 찾아 나눈다(가장 긴 채워진 구간 N 개 사이의 가운데). AI 는 칸 간격을 고르게 그리지 않는다.
   - **크기**: 모든 칸(정지 포함)을 후보와 같은 키로(후보가 캔버스에서 차지하는 비율 그대로), 머리 폭은 **후보의 머리 폭**에 맞춘 뒤 **목(키의 42%) 아래만** 세로로 늘려 키를 맞춘다.
     예전에는 첫 칸(정지)의 머리를 기준으로 했는데, 후보는 머리를 0.42 로 맞췄고 걷기 그림은 맞추기 전의 AI 원본을 보고 그려서 서 있을 때와 걸을 때 머리 크기가 달라졌다.
     머리 폭은 **완성된 키의 위 22% 안에서**, 모든 칸이 같은 높이에서 잰다 (`HEAD_PART`). 예전에는 칸마다 제 키의 30% 를 쟀는데, AI 가 그린 키가 칸마다 달라 재는 높이가 어긋났고
     옆으로 퍼진 곱슬머리가 어떤 칸에서만 걸려 얼굴이 7% 커졌다 작아졌다 했다 (2026-12-11 운영).
     머리만 맞추면 키가, 키만 맞추면 머리가 칸마다 달랐다. 
   - **상체 고정 (`UpperBodyLock`)**: 걷는 칸의 얼굴·상체를 정지 칸 그림으로 바꾸고 다리만 그 포즈 것을 쓴다. 칸이 바뀔 때 상체 그림이 달라지는 비율이 실제 하객 2명에서 49% → 0%, 47% → 0%.
     1) **몸통 띠(키의 46~62%)가 가장 비슷해지는 배율·위치**를 찾는다. 머리 폭으로 맞추면 머리를 크게 그린 칸의 몸이 작아진다. 모든 크기·위치를 다 재면 느려서, 듬성듬성 훑어 상위 5곳만 꼼꼼히 다시 잰다 (하객 13명 65칸에서 다 잰 것과 결과가 같았다). 2) 그 아래를 바닥까지 세로로 늘리거나 줄인다.
     3) 키의 58~80% 사이에서 **두 그림이 가장 비슷한 점을 따라 왼쪽에서 오른쪽으로 이어지는 선**(최소 비용 경로)을 찾아 위는 정지 칸, 아래는 포즈를 쓴다. 일직선으로 자르면 손·허리에 이음매가 보였다.
     4) **손**: 짧은 소매면 선이 손목을 지나가서 팔은 정지 칸, 손은 포즈 것이 되어 손이 오르내리고 팔 길이가 달라 보였다. 피부색 덩어리로 손을 찾아(맨다리·베이지 옷은 위치와 폭으로 거른다)
     포즈의 손 중 삐져나온 부분을 지우고 정지 칸의 손을 외곽선·손목시계와 함께 얹는다. 선을 손 아래로 돌리는 방법은 손 옆 치마의 외곽선이 끊겨서 버렸다.
     포즈의 손을 지운 자리가 손과 옷 사이의 가는 틈으로 남으면 옆의 외곽선 색으로 메운다.
     포즈에서는 정지 칸의 손과 절반 이상 겹치는 덩어리만 손으로 본다 — 베이지 바지의 뒤쪽 허벅지를 손으로 보고 지워 세로 줄무늬가 남은 하객이 있었다 (2026-12-11 운영).
     장갑은 피부색이 아니라서 찾지 못한다. **손에 든 물건을 AI 가 몇 칸에서 빼먹으면 고치지 못한다** — 하객 11명 중 1명(팔에 건 겉옷)이 그랬고, 정지 칸의 겉옷을 손으로 얹어 고쳤다.
     똑같이 비슷하면 아래쪽에서 잇는다 — 윗옷 밑단까지 정지 칸이 되어, 아랫줄 칸에서 티셔츠·점퍼를 짧게 그려도 밑단이 오르내리지 않는다.
     다른 옷으로 그려진 칸은 잇지 않고 위의 "크기" 방식으로 맞춘 칸을 그대로 쓴다: 몸통의 점별 색 차이 평균이 120 초과(실제 하객 11명 16~102)이거나, 몸통의 **평균 색** 차이가 60 초과(실제 0~32, 빨강 옷과 주황 옷 110).
     점별 차이만으로는 "같은 점퍼를 짧게 그린 칸"(102)과 "색이 다른 옷"(112)을 가르기 어려웠다. 차이는 캐릭터가 있는 점만으로 평균 낸다 — 빈 배경까지 세면 옷 색이 전혀 달라도 작게 나온다.
     예전에 상체를 복사했다가 팔이 굳어 보여 버렸는데, 사용자가 상체가 흔들리는 것보다 고정된 쪽이 낫다고 정했다 (2026-12-11).
   - **방향**: 칸마다 얼굴 방향을 직접 재서(`FaceDirection`) 왼쪽이면 뒤집는다. 예전에는 아래의 후보 비교만 써서, 후보가 오른쪽을 보면 시트 전체가 거꾸로 뒤집혀 뒷걸음질했다.
     얼굴을 못 찾거나 정면일 때만 예전 방식을 쓴다: 머리·어깨(키의 위 절반)를 32x32 로 줄여 "왼쪽 보는 후보" 와 "후보를 좌우 반전한 것(오른쪽 보기)" 에 비교하고, 왼쪽에 가까우면 뒤집는다.
     AI 가 6칸을 통째로 반전해 그린 적도, 그대로 그린 적도, 따로 부른 한 칸만 반대인 적도 있어서 프롬프트로는 못 막고 매번 재야 한다.
     하객 화면은 시트가 오른쪽을 본다고 보고 왼쪽으로 걸을 때만 뒤집는다 — 방향이 틀리면 뒷걸음질처럼 보인다.
   - **배치**: `WALK_LAYOUT = {0,1,5,2, 3,2,0,4, 1,5,2,3}` (사용자가 예시 걸음을 보며 정한 순서). 머리 가운데를 칸 가운데에, 발을 칸 바닥에.
     넓게 벌린 다리가 옆 칸으로 넘어가지 않게 칸 밖은 잘라 그린다. 하객 화면은 0번 칸(정지)에서 1~2초 서 있다가 1번 칸부터 걷는다.
   - **자동 검사 (`SheetCheck`)**: 다 만든 시트를 정지 그림과 비교해 다른 점을 `guest_character.sprite_issues`(V14)에 적고 관리자 화면에 "확인 필요" 로 보여 준다. **다시 만들지는 않는다**(비용). 검사가 실패해도 하객의 입장은 막지 않는다.
     기준은 운영 하객 11명과 문제가 있던 시트로 쟀다: 머리 폭 차이 5%(정상 3% 안, 문제 8%), 정지 그림 옷 색 중 사라진 비율 10%(정상 1% 이하, 문제 30%), 정지 그림보다 늘어난 몸 안 구멍 100px(정상 40 안, 문제 139~358).
     다리 모양(`LEG_POSE`)은 기준 그림 `walk-legs.png`(정상 하객 17명의 다리 윤곽 평균)와 겹치는 정도로 본다: 60% 미만이면 표시(정상 77~94%, 한쪽 다리만 들어 절뚝이던 시트 49%). 이 표시가 뜨면 걷는 시트를 다시 뽑는다.
     바닥까지 오는 치마는 멀쩡해도 걸릴 수 있다. 자동으로 다시 만들지 않는 것은 사용자 결정이다 (직접 보고 고친다, 2026-12-11). 가짜 생성기의 막대 다리는 늘 걸린다.
     못 잡는 것: 손에 든 겉옷처럼 작은 물건이 빠진 칸(옷 색 차이 1%), 서 있는 그림 자체의 문제.
8. **무손실 WebP 로 저장 (`WebpEncoder`)**: 후처리는 PNG 를 돌려주고, 처리기가 저장할 때 무손실 WebP 로 바꾼다 (`candidates/0-0-{무작위}.webp`, `sprite-{무작위}.webp`, `image/webp`).
   하객 화면은 정원의 모든 캐릭터 시트를 내려받아서 파일 크기가 곧 첫 로딩 시간이다. 실제 Gemini 걷기 시트(768x576)로 재 보니 PNG 약 400KB → WebP 약 135KB(1/3),
   후보(192px)는 약 35KB → 20KB, 픽셀은 하나도 바뀌지 않았다. 하객 200명이면 걷기 시트만 약 80MB → 27MB.
   - 손실 압축은 쓰지 않는다: 도트 경계와 반투명 가장자리에 얼룩이 생긴다.
   - Java 기본 `ImageIO` 는 WebP 를 못 써서 `webp-imageio`(libwebp 네이티브를 jar 에 포함: Linux x86_64 = Railway, Windows x64 = 개발 PC)를 쓴다.
     이 라이브러리가 `ImageIO` 에 WebP **읽기**도 붙여서, 걷기 시트를 만들 때 WebP 후보를 다시 읽는 곳(방향 비교 등)은 고칠 필요가 없었다.
   - AI 원본(`-source`)은 바꾸지 않는다: AI 에 다시 보내는 파일이라 받은 그대로(JPEG) 둔다.
   - 이미 PNG 로 저장된 예전 캐릭터는 그대로 둔다 (키가 DB 에 있어서 PNG 주소로 계속 내려간다).

---

## 9. 저장소와 오류 처리

**StorageService**: 파일 저장을 인터페이스로 감쌌다. `.env` 의 `STORAGE` 로 구현을 고른다 (`StorageConfig`, 생성기를 고르는 것과 같은 방식. 알 수 없는 값이면 시작하지 않는다).

| `STORAGE` | 구현 | 하객 폰이 그림을 받는 곳 |
|---|---|---|
| `local` (기본) | `LocalStorageService` — `./storage` 폴더 | 백엔드 `/files/...` (상대 주소라 프론트 개발 서버·Vercel 이 백엔드로 넘긴다) |
| `r2` | `R2StorageService` — Cloudflare R2 (AWS SDK 의 S3 클라이언트) | 공개 버킷 주소 `R2_PUBLIC_URL/...` 에서 바로 (싱가포르 서버를 거치지 않는다) |

**공개·비공개는 키 이름으로 정한다**: `private/` 로 시작하는 키(원본 사진 `private/characters/{id}/photo.jpg`, AI 원본 `…-source`)는 비공개다.
- 이유: 캐릭터 `id` 는 정원 목록 API 에 그대로 나간다. 원본 사진을 공개 경로에 두면 실패 후 사진이 남아 있는 1시간 동안 `…/{id}/photo.jpg` 로 남의 얼굴 사진을 열 수 있다 (R2 이전 로컬 저장소가 실제로 그랬다).
- R2: 비공개 키는 **공개 주소가 없는 별도 버킷**(`R2_PRIVATE_BUCKET`)에 둔다. 버킷에 공개 주소를 붙이면 그 버킷의 모든 파일이 열리기 때문에 폴더가 아니라 버킷으로 나눴다.
- 로컬: 같은 폴더에 두되 `/files/private/**` 는 404 (`LocalStorageService.servable`).
- 두 구현 모두 비공개 키에는 `publicUrl` 을 만들지 않는다 (`IllegalArgumentException`) — 실수로 응답에 넣으면 바로 드러난다.

**R2 설정** (`R2StorageService`, `StorageConfig.s3`)
- `endpoint` = `https://{계정ID}.r2.cloudflarestorage.com`, region `auto`, path-style.
- 체크섬은 필요할 때만(`WHEN_REQUIRED`): AWS SDK 2.30 부터 기본으로 붙이는 새 체크섬을 R2 가 다 받지 않아 Cloudflare 가 권하는 설정이다.
- HTTP 는 JDK 기본(`url-connection-client`)만 쓰고 SDK 의 netty·apache 클라이언트는 뺐다 (jar 크기).
- 값이 하나라도 비면 어느 `.env` 키인지 알려 주며 시작하지 않는다.
- **공개 버킷에 CORS 가 필요하다**: 하객 화면(PixiJS)은 그림을 `fetch` 로 받는데 주소가 다르다(R2). 허용 주소: 개발 `http://localhost:5173`, `5174`, 운영 `https://wedding.cwon.dev`, `https://wedding-admin.cwon.dev`. 빠뜨리면 정원 캐릭터가 하나도 안 뜬다.

**캐시** (R2 가 파일마다 `Cache-Control` 을 저장해 두고 그대로 내려준다)
- 캐릭터 그림·걷기 시트: `public, max-age=31536000, immutable`. **만들 때마다 새 이름**(`sprite-{무작위 8글자}.webp`)이라 같은 주소의 내용이 바뀌지 않아 오래 보관해도 안전하다.
  걷기 시트를 다시 만들면 DB 가 새 키를 가리킨 뒤 예전 파일을 지운다.
- 웨딩 사진·비공개 파일: `no-store` — 웨딩 사진은 하객 폰에 남기지 않는다(예전 결정 그대로).
- 로컬 저장소일 때는 예전처럼 갤러리만 Vercel CDN 이 1년 보관하고(`GalleryCdnCacheFilter`) 브라우저는 `no-store`.

**저장소를 바꾸면 예전 파일을 옮겨야 한다**: DB 에는 키만 있고 주소는 지금 저장소가 만든다. `local` 에서 `r2` 로 바꾸면 예전 파일(웨딩 갤러리, 이미 만든 캐릭터)이 R2 에 없어서 깨진다 —
개발 DB 에서 실제로 예전 테스트 캐릭터가 정원에서 사라졌다 (개발 데이터는 2026-12-07 에 모두 지웠다).
운영에서 옮길 파일은 웨딩 갤러리 사진 4장뿐이다 (2026-12-07 기준, 하객 캐릭터 0명 — 만들기가 잠겨 있다. 신랑·신부 그림은 프론트 정적 파일이라 저장소와 상관없다).
그래서 복사 기능을 만들지 않고, R2 로 바꾼 뒤 관리자 화면에서 4장을 지우고 다시 올리기로 했다. **운영은 지금 R2 를 쓴다** (운영 버킷, 공개 그림은 커스텀 도메인).

**실제 R2 로 확인한 것** (2026-12-07, 개발 버킷, 가짜 생성기): 캐릭터 만들기 → 걷기 시트까지 공개 버킷에 올라가고 공개 주소에서 `image/webp`, `Access-Control-Allow-Origin: http://localhost:5173`, 1년 캐시로 열린다.
비공개 버킷에는 AI 원본만 남고(원본 사진은 후보가 준비되자 지워짐), 원본 사진 경로는 공개 주소·로컬 `/files` 모두 404. 하객 화면 정원에 R2 그림으로 그려진다.

**오류 응답**: `ApiException(상태코드, 코드, 메시지)` 를 던지면 `ApiExceptionHandler`(`@RestControllerAdvice`)가 같은 모양으로 응답한다.

```json
{ "code": "ALREADY_CREATED", "message": "이 기기에서는 이미 캐릭터를 만들었어요." }
```

프론트는 `code` 로 분기하고 `message` 를 화면에 그대로 보여 준다.
`server.error.include-stacktrace: never` 로 오류 시 서버 내부 경로가 노출되지 않게 했다.

---

## 10. 테스트

| 테스트 | 확인하는 것 |
|---|---|
| `FakeImageGeneratorTest` | 가짜 후보가 64px 꼬마 비율(비율 검사 통과)인지, 가짜 걷기가 3x2 한 장이라 같은 후처리로 12칸 시트가 되는지 |
| `WalkSheetTest` | 걷는 칸의 얼굴·상체는 정지 칸과 픽셀까지 같고 다리만 다름, 칸마다 손 높이가 달라도 손은 정지 칸과 같음, 윗옷 길이가 달라도 밑단은 정지 칸과 같음, 손과 바지 사이에 틈이 없음, 베이지 바지를 손으로 보고 지우지 않음, 옷이 다르게 그려진 칸에는 정지 칸 상체를 붙이지 않음, 보라 옷은 지우지 않기, 곱슬머리가 있어도 모든 칸의 머리 폭이 같음(둘 다 예전 방식으로 되돌리면 실패하는 것 확인), 자동 검사(얼굴 크기·옷 색·구멍·다리 모양), 얼굴이 보는 쪽 알아보기, 후보가 반대쪽을 봐도 시트는 모두 오른쪽 보기, 후보의 머리 비율 0.40·0.45 → 0.42 로 맞추기, 크게 틀린(0.29) 후보는 고치지 않음, 걷기 시트 모든 칸이 후보와 같은 머리 비율, 칸마다 크기·다리 길이·방향을 섞은 가짜 6포즈로: 배치표 순서, 모든 칸이 후보와 같은 키·같은 머리 폭·발이 바닥, 모두 오른쪽 보기, 작은 보라 틈 제거, 머리 비율로 길쭉하거나 머리가 큰 후보 알아보기(기준 새 신랑 0.42, 범위 0.40~0.46) |
| `GeminiSpriteSheetGeneratorTest` | 캐릭터 다음에 포즈 템플릿, 3:2 2K 요청, JPEG/PNG 형식 알아내기, 이미지 없음 = 재시도할 수 있는 오류, 프롬프트(상체 크기·도트·방향, 도트 굵기는 IMAGE 1 그대로이고 "큰 블록·굵은 외곽선" 요청 없음, 모든 칸에서 머리와 몸을 같은 방향으로, 상체 고정, 치마를 바지로 바꾸지 않기), 포즈 템플릿의 상체가 6칸 모두 같은지(픽셀), 템플릿 없으면 시작 거부 |
| `CharacterGenerationProcessorTest` | 빠진 칸만 다시 만들기, AI 사용 불가 예외는 감싸지 않고 그대로, AI 원본 같이 저장, 머리 비율이 틀린 칸만 한 번 더(최대 2장), 얼굴이 반대쪽이면 사진을 뒤집어 한 번 더·그래도 반대면 그림을 뒤집기, 걷기 시트 자동 검사 결과를 적고 다시 만들어 괜찮으면 지우기, 걷기는 고른 후보의 AI 원본으로(없으면 후보 그림), 후보·걷기 시트를 무손실 WebP(`image/webp`)로 만들 때마다 새 이름으로 저장, 걷기 시트를 다시 만들면 예전 파일 삭제, AI 원본은 비공개 키(확장자와 상관없이), 성공한 장 보관, 일부 거절이면 있는 후보로 고르기, 모두 거절이면 거절 예외, 포기 시 처리, 원본 사진 삭제 시점 |
| `AdminCharacterResponseTest` | 포트폴리오 동의와 확인할 점은 관리자 응답에만, 하객용 응답에는 그 칸이 없음 |
| `ProfanityFilterTest` | 비속어와 변형(씨1발, 초성, 영어)을 하트로, 멀쩡한 말 20여 개(시발점, 다시발전, 보지 못해서, 새끼 고양이, 3개년)는 그대로, 바꾼 글이 원래 길이의 두 배를 넘지 않음 |
| `GuestCharacterTest` | 다시 만들기 횟수(5), 실패 이유, 사진 떼어 내기 |
| `CharacterServiceTest` | 하객 인원이 다 차면 `full` + `GUESTBOOK_FULL`(사진 저장 전), 한 명이라도 남으면 아님, 서버 잠금(닫혀 있거나 값이 없으면 `CREATION_CLOSED`, 사진 저장 전; 오타 값이면 시작 거부), 사진만으로 만들기 시작, 필수 동의 없으면 `CONSENT_REQUIRED`(사진 저장 전), 동의 시각·포트폴리오 동의 저장, 포트폴리오는 선택, AI 작업 자리가 다 차면 `GENERATION_BUSY`, 사진 없으면 `PHOTO_REQUIRED`, 고를 때 이름·메시지 저장, 빈 이름·메시지 거절, 이름 10자·메시지 50자 경계(공백 제외), 만드는 중에도 저장된 후보부터 내려주기, 관리자 삭제(표시만, 내용·파일 그대로), 만드는 중에도 삭제 가능, 관리자 목록에서 삭제한 것 빼기, 삭제한 것만 보기, 관리자에게는 이름을 쓰기 전이어도 후보 그림 보여 주기, 완전 삭제(기록 DELETE + 지울 파일 전부, 삭제 안 한 것·만드는 중이면 거절), 하객 수는 삭제한 것 빼고 세기, 보관 기간 끝 포트폴리오 비동의·관리자 삭제 캐릭터를 소프트 삭제(행 유지, 이름·메시지·그림 경로 null, 후보 행도 유지) + 파일 삭제, 없는 캐릭터 404 |
| `R2StorageServiceTest` | 키로 버킷 고르기(`private/` → 비공개), 캐릭터 그림 1년 캐시·웨딩 사진과 비공개는 no-store, 공개 주소, 비공개 키는 공개 주소 거부, 설정값이 비면 시작 거부 (S3 클라이언트는 가짜) |
| `LocalStorageServiceTest` | 갤러리 캐시 규칙, `private/` 경로는 `/files` 로 안 내려줌, 비공개 키는 공개 주소 거부 |
| `WebpEncoderTest` | PNG → WebP 파일(RIFF/WEBP 머리), 무손실이라 투명도까지 픽셀이 그대로, 이미지가 아니면 예외 |
| `ImagePostProcessorTest` | 배경 제거, 자르기, 바닥 정렬, 외곽선 안쪽 색 보존, 갇힌 틈 둘레의 보라 빼기, 피부만 0.18 밝히기(머리·옷 그대로), 작은 이미지 확대 금지 |
| `GeminiCandidateGeneratorTest` | 가짜 서버(`MockRestServiceServer`)로 문서대로 요청하는지, 사진 다음에 몸통 템플릿·그림체 참고를 순서대로 보내는지, 프롬프트(얼굴 없는 몸통, 얼굴은 사진에서만, 꼬마 비율, 사진 속 표정, 글자 금지), 참고 그림 없으면 시작 거부, 응답 해석, 이미지 없음 = 사진 거절, HTTP 오류(429 등)는 재시도 대상, 402·401·403 은 `AiUnavailableException`, 도트 굵기(v12: 신랑·신부 정도 키 약 64픽셀로 도트가 보이게, 매끈하면 틀림 / v9 의 40블록·"참고보다 가늘게 금지" 없음), 머리 크기를 새 신랑 비율(폭 40~44%, 높이 38%, 회색 머리와 같게)로, 외곽선은 순수 검정(v10), 신부 얼굴을 보여 주지 않음(v13), 예쁘게 그리는 공통 규칙과 닮는 요소를 나눠 적음(v14), 눈 크기는 범위 안에서 사진대로·피부는 밝되 사람마다 다르게(v15), 키 누락 |
| `DeviceIdFilterTest` | 쿠키 우선, 쿠키만 지웠으면 사본으로 같은 ID 되살리기, 형식이 틀린 사본 무시, 응답에 ID 싣기 |
| `MyCharacterResponseTest` | 사진이 남았으면 `hasPhoto`, 지워졌으면 아님 |
| `CharacterResponseTest` | 삭제한 캐릭터는 이름·메시지·그림을 빼고 흔적만 내려주기 |
| `RetentionCleanupTest` | 보관 기간 전에는 그대로, 지나면 지울 캐릭터의 파일 삭제 |
| `PurgeTargetsQueryTest` | 지울 대상 조회문에 "포트폴리오 비동의 또는 관리자 삭제" 두 조건이 다 있는지 (실제 DB 테스트가 없어 문장만 확인) |
| `GuestbookServiceTest` | 웨딩 사진 20장 상한, 사진 순서 저장·오래된 목록 거절·새 사진은 맨 뒤, 신랑·신부 멘트 공백 정리·빈 값은 null·100자까지 저장·초과 거절 |
| `ErrorSummaryTest` | 오류 응답(HTTP 400 본문)·원인 예외에 섞인 사진 Base64 를 지우는지, 300자로 자르는지, 오류 종류·메시지는 남기는지 |
| `GenerationWorkerTest` | 대기 작업이 많아도 동시에 3개까지만, 하나 끝나면 그 자리에 다음 작업, 대기 작업이 없으면 자리를 돌려줌, AI 사용 불가면 재시도 없이 바로 `AI_UNAVAILABLE` + 관리자 경고, 생성이 성공하면 경고 내림 |
| `AiHealthTest` | 크레딧 소진·키 문제별 문구, 계속 실패해도 처음 시각 유지, 성공하면 내림 |
| `FailedPhotoCleanupTest` | 실패한 지 1시간 지난 캐릭터의 사진을 DB 와 저장소에서 지움 |
| `GenerationJobTest` | 실패와 멈춤 복구가 같은 재시도 규칙(최대 3회)을 따르는지, 사진 거절은 바로 FAILED |

`CharacterGenerationProcessorTest` 는 DB 대신 Mockito 가짜 저장소와 메모리 파일 저장소를 쓴다.
조건부 UPDATE(다시 만들기 연타)처럼 DB 가 있어야 증명되는 부분은 실제 DB 로 따로 확인했다 (CLAUDE.md 의 Testing 참고).

`MockRestServiceServer` 는 진짜 서버 대신 요청을 가로채 미리 정한 응답을 돌려준다.
크레딧 없이(비용 0) 연동 코드를 검증할 수 있지만, 문서와 실제 서버가 다를 수 있으니 실제 호출로 한 번은 확인해야 한다.

```bash
./gradlew test
```

**CI (`.github/workflows/ci.yml`, 2026-12-14)**: develop·main 에 push 하거나 PR 을 열면 GitHub Actions 가 우분투 + Java 21 로 `./gradlew test` 를 돌린다.
그 전에는 테스트를 개발 PC 에서 손으로만 돌려서, 빠뜨리면 깨진 코드가 main 으로 가 Railway 에 배포될 수 있었다.
비밀 값을 넣지 않았다 — 테스트가 가짜 AI·가짜 저장소만 쓰고 DB 에 붙지 않기 때문이다 (`.env` 없는 새 사본에서 통과 확인). 실패하면 테스트 보고서(`build/reports/tests/test`)를 올린다.
CI 가 Railway 배포를 막지는 않는다 (Railway 는 main 에 push 되면 따로 배포한다) — main 에 합치기 전에 develop 의 CI 결과를 본다.

---

## 11. 요청 하나를 끝까지 따라가기

| # | 어디서 | 무슨 일이 |
|---|---|---|
| 1 | 브라우저 | 링크 접속 → 배경을 그리고 `GET /api/characters` |
| 2 | `DeviceIdFilter` | 쿠키가 없으니 `wg_device` 발급 |
| 3 | `CharacterController.list` | 완성된 캐릭터 목록 + `syncCursor` → 정원에 하객들이 걸어 다님 |
| 4 | 프론트 만들기 창 | `GET /me` → `NO_CHARACTER` → 사진 화면 |
| 5 | 프론트 | 사진을 1024px JPEG 로 줄여서 `POST /api/characters` |
| 6 | `CharacterService.create` | 규칙 검사 → 사진 저장 → `PENDING_CANDIDATES` 저장 → 대기열에 CANDIDATES → 바로 응답 |
| 7 | 프론트 | 후보 칸 4개 "픽셀 옷 입는 중..." , 2초마다 `GET /me` 로 저장된 후보부터 채움 |
| 8 | `GenerationWorker` | `SKIP LOCKED` 로 작업을 꺼내 RUNNING |
| 9 | `CharacterGenerationProcessor` | 생성기 → 후보 4장 → 후처리 → 저장 → `CHOOSING` |
| 10 | 프론트 | 후보 선택 → 이름·메시지 입력 (실패하면 FAILED → 이유에 맞게 다시 시도, 기기당 5번) |
| 11 | `CharacterService.choose` | 이름·메시지 검사 → 조건부 UPDATE 로 `PENDING_SPRITE` → 대기열에 SPRITE. 프론트는 창을 닫고 정원에 "입장 대기 중..." |
| 12 | 워커 + 처리기 | 걷기 시트 생성 → 저장 → `COMPLETE` |
| 13 | 프론트 | 2초마다 확인하다 `COMPLETE` → 같은 자리에서 걷는 캐릭터로 바뀜 + 말풍선 |
| 14 | 다른 하객 폰 | 10초 안에 since 폴링으로 받아 정원에 등장 |

---

## 12. 현재 상태와 알려진 약점

**동작하는 것**: 실제 Gemini 로 캐릭터 만들기 전체 흐름(사진 + 동의 → 캐릭터 1장 → 이름·메시지 → 입장 대기 → 걷기 시트), 기기당 제한, 정원 표시,
동시 처리 3개와 붐빌 때 거절, 실패 이유별 화면과 다시 만들기, 관리자 삭제. 로컬에서 실제 호출로 여러 번 확인했다 (2026-12-04).

| 항목 | 상태 |
|---|---|
| 운영 배포 (Railway 싱가포르 + 운영 Supabase, 볼륨 `/app/storage`) | 완료. 캐릭터 만들기는 운영에서 잠겨 있다 (프론트 `VITE_CHARACTER_CREATION`) |
| 캐릭터 만들기 (Gemini 후보 1장 + 걷기 6포즈) | develop 에서 개발·테스트 중. 운영 반영 때 Railway 에 `CANDIDATE_GENERATOR=gemini`, `SPRITE_GENERATOR=gemini` 필요. 서버 잠금 `CHARACTER_CREATION` 은 하객에게 열 때만 `open` |
| 신랑·신부 캐릭터 | 정지 그림 + 대기 애니메이션 시트 (`tools/character-art`). 새로 뽑아 봤지만 지금 그림을 유지하기로 했다 |
| 관리자 API | 예식 정보, 갤러리, 현황, 캐릭터 삭제 (15장) |
| 저장소 | 운영은 `STORAGE=r2` (Cloudflare R2 운영 버킷, 공개 그림은 커스텀 도메인). 로컬은 `local` 또는 개발 버킷 `r2` (9장). 캐릭터 그림은 무손실 WebP |
| 예식 뒤 | 2027-05-01 정리(`RetentionCleanup`) 후 남은 방명록을 JSON 으로 내보내 프론트에 정적으로 띄우고 백엔드는 내릴 계획 |

**알려진 약점**

- 사진은 `storage.put` 후 DB 저장이 실패하면 파일만 남는다 (정리 작업 없음).
- (해결됨) 일시적 오류로 실패한 뒤 남는 원본 사진 → 1시간 뒤 `FailedPhotoCleanup` 이 지운다.
- 다시 만들기 5번을 다 쓴 기기는 더 만들 수 없다 (기본 캐릭터 같은 탈출구가 없다). 장애로 모두가 실패하는 상황을 막으려면
  예식 전에 크레딧을 넉넉히 충전하고 예산 알림을 걸어 둔다.
  (해결됨) 예식 후 정리는 `RetentionCleanup` 이 2027-05-01 에 한다.
- (해결됨) 워커가 AI 호출 중에 서버가 꺼지면 작업이 `RUNNING` 으로 남던 문제 → `StaleJobRecovery` (8장)

---

## 13. 실행 방법

이 PC 의 기본값은 Java 8 / Node 14 (회사 프로젝트용) 이므로 이 프로젝트는 버전을 지정해서 실행한다.

1. `.env.example` 을 `.env` 로 복사해 DB 접속 정보를 채운다 (Supabase > Connect > JDBC > Session pooler).
2. IntelliJ 에서 Project SDK 를 Java 21(`C:\Program Files\Java\jdk-21`)로 지정하고 `WeddingBackendApplication` 실행.
   또는:

```bash
JAVA_HOME="/c/Program Files/Java/jdk-21" ./gradlew bootRun
```

이미지 생성기는 `.env` 의 `CANDIDATE_GENERATOR` (`fake` | `gemini`), `SPRITE_GENERATOR` (`fake` | `gemini`) 로 고른다.

---

### 배포 (Railway)

- `main` 브랜치를 Railway 가 레포의 `Dockerfile` 로 빌드해 배포한다 (지역 Singapore, 운영 DB 는 별도 Supabase `wedding-guestbook-prod`).
- 포트는 Railway 가 `PORT` 환경변수로 정해 준다 → `server.port: ${PORT:8080}` (로컬은 8080).
- 첫 배포가 빌드 11초 만에 실패했다: Windows 에서 커밋한 `gradlew` 에 실행 권한이 없어서(`100644`) 리눅스 빌드가 `Permission denied`.
  git 에 실행 권한을 주고(`git update-index --chmod=+x gradlew`), `Dockerfile` 에도 `RUN chmod +x gradlew` 를 넣어 다시 빠져도 괜찮게 했다.
- 저장소는 R2 다: Railway 에 `STORAGE=r2` 와 `R2_*` 값(운영 버킷)이 들어 있다 (9장). 예전 `local` 시절에는 재배포해도 파일이 남게 Railway Volume 을 `/app/storage` 에 붙였다.
- 운영 환경변수: `DB_URL`/`DB_USERNAME`/`DB_PASSWORD`(운영 DB), `ADMIN_TOKEN`(개발용과 다른 긴 값), `DEVICE_COOKIE_SECURE=true`, `CORS_ALLOWED_ORIGINS=https://wedding.cwon.dev,https://wedding-admin.cwon.dev` (하객·관리자 화면 둘 다. Vercel rewrite 가 브라우저의 Origin 헤더를 그대로 넘기므로 같은 주소처럼 보여도 Spring 은 CORS 검사를 한다. 빠지면 저장·업로드만 403 "Invalid CORS request").

## 14. 공부 순서와 확인 질문

1. `CharacterStatus.java`, `V1__init.sql` — 데이터 모양과 단계
2. `CharacterController` → `CharacterService` — 요청과 규칙, 특히 조건부 UPDATE
3. `GenerationWorker` → `CharacterGenerationProcessor` — 대기열과 트랜잭션 분리
4. `GenerationConfig`, `GeminiCandidateGenerator`, `ImagePostProcessor` — 생성기 교체 구조와 후처리

스스로 답해 보기:

- "이 캐릭터로 할게요" 버튼을 두 번 빠르게 누르면 서버에서 정확히 무슨 일이 일어나는가?
- V1 마이그레이션에서 `regen_count` 줄을 지우면 안 되는 이유는?
- 후보 4장 중 1장이 시간 초과로 실패하면 몇 장 분의 비용이 드는가? 1장이 거절이면?
- 원본 사진을 CHOOSING 이 되는 순간 지워도 괜찮은 이유는?
- 워커가 AI 호출 도중 서버가 꺼지면 그 작업은 어떻게 되는가? `stale-after` 를 1분으로 줄이면 어떤 문제가 생기는가? (8장 참고)
- 하객 화면이 처음엔 전체를, 다음부터는 변경분만 받는 건 어떤 값 덕분인가?
- `GenerationConfig` 에서 `default` 분기가 예외를 던지면 어떤 점이 좋은가?

---

## 15. 예식 정보, 웨딩 갤러리, 관리자 API (guestbook/, admin/)

| API | 누가 | 하는 일 |
|---|---|---|
| `GET /api/guestbook` | 하객 화면 | 예식 정보: 이름, 일시, 장소·주소, 지하철·버스·주차, 양가 계좌 목록, 신랑·신부 말풍선 멘트 |
| `GET /api/gallery` | 하객 화면 | 웨딩 사진 목록 (최대 20장) |
| `GET /api/admin/status` | 관리자 | 캐릭터 수 / 상한(200), 사진 수 / 상한(20), AI 경고(`aiProblem`: 크레딧 소진·키 문제면 문구와 시각, 아니면 null) |
| `GET`, `PUT /api/admin/guestbook` | 관리자 | 예식 정보 읽기 / 저장 |
| `POST /api/admin/gallery` (multipart) | 관리자 | 사진 추가. 20장이 차면 409 `GALLERY_FULL` |
| `DELETE /api/admin/gallery/{id}` | 관리자 | 사진 삭제 (파일도 지움) |
| `PUT /api/admin/gallery/order` | 관리자 | 사진 순서 저장: `{ photoIds: [...] }` 보여 줄 순서대로 전부. 지금 사진들과 다르면 400 `INVALID_ORDER` |
| `GET /api/admin/characters` | 관리자 | 하객 캐릭터 (삭제한 것은 빼고, 최신순). 이름을 쓰기 전이면 고른 그림이 없어서 만들어진 후보 그림을 대신 준다 (`imageForAdmin`). 하객용 목록에는 주지 않는다. 포트폴리오 동의(`portfolioConsent`)와 걷기 시트 자동 검사 결과(`spriteIssues`)도 관리자에게만 (`AdminCharacterResponse`) |
| `DELETE /api/admin/characters/{id}` | 관리자 | 삭제: 정원·방명록 목록에서 뺀다 (`deleted` 표시만, 내용은 남아 복구 가능) |
| `GET /api/admin/characters/deleted` | 관리자 | 삭제한 캐릭터만 (최신순) |
| `DELETE /api/admin/characters/{id}/permanent` | 관리자 | 완전 삭제: DB 기록과 그림 파일까지. 삭제한 캐릭터만(아니면 409 `NOT_DELETED`), 만드는 중이면 409 `STILL_GENERATING` |

- **계좌는 jsonb 한 칸**: 계좌 수가 정해져 있지 않아 `[{holder, bank, number}]` 목록을 `@JdbcTypeCode(SqlTypes.JSON)` 으로 저장한다.
  표를 따로 만들 만큼 따로 조회할 일이 없다.
- **관리자 보호 (`AdminTokenFilter`)**: 로그인 대신 `.env` 의 `ADMIN_TOKEN` 과 같은 값을 `X-Admin-Token` 헤더로 보내야 통과한다.
  두 사람만 쓰는 화면이라 계정 관리 없이 비밀 값 하나로 충분하다.
  - 서버에 값이 없으면 관리자 API 전체를 403 으로 막는다. 설정을 빠뜨린 채 배포해도 열린 채로 남지 않게.
  - 비교는 `MessageDigest.isEqual` (입력과 상관없이 같은 시간): 응답 시간 차이로 한 글자씩 맞춰 보는 공격을 막는다.
  - CORS 사전 요청(OPTIONS)에는 헤더가 없어서 검사하지 않는다.
- **신랑·신부 말풍선 멘트 (V8)**: `groom_message`, `bride_message` 각 1개. 하객 화면이 기본 멘트와 번갈아 보여 준다.
  저장할 때 앞뒤 공백을 지우고, 비었으면 null(기본 멘트만), 100자(`MAX_COUPLE_MESSAGE_LENGTH`, 하객 메시지와 같은 상한)를 넘으면 400 `INVALID_INFO`. 처음엔 40자였다가 늘렸다 — V8 컬럼이 varchar(100) 이라 마이그레이션은 필요 없었다 (V8 파일의 "40자" 주석은 적용된 파일이라 고치지 않는다).
  컬럼은 varchar(100) 으로 여유 있게 두고 길이는 서비스가 검사한다 (상한을 바꿀 때 마이그레이션이 필요 없게).
- **캐릭터 삭제** (예전 "숨기기" 를 바꿈): 하객의 삭제 요청이나 부적절한 캐릭터에 쓴다. **삭제 표시(`deleted`)만 켜고 이름·메시지·그림 파일은 그대로 둔다**
  — 나중에 복구해 달라고 하면 표시만 끄면 된다. 표시가 바뀌면 `@PreUpdate` 가 `updatedAt` 을 갱신해 다른 하객 화면도 since 폴링으로 10초 안에 정원에서 뺀다.
  하객용 목록(`CharacterResponse.of`)은 삭제 표시만 `deleted: true` 로 내려주고 이름·메시지·그림은 빼서 보낸다 (개발자 도구로도 못 보게). 관리자 목록에서는 빠진다.
  파일을 건드리지 않아서 만드는 중이어도 지울 수 있다. 기기는 그대로라 그 하객이 새로 만들 수는 없다.
  **하객 상한(200명)과 현황의 하객 수에서는 뺀다** (`countByGuestbookIdAndDeletedFalse`). 예전에는 삭제한 것도 세서 현황(삭제 포함)과 하객 목록(삭제 제외)의 수가 달랐고, 삭제해도 자리가 비지 않았다.
- **완전 삭제 (`deletePermanently`)**: 삭제한 캐릭터를 DB 에서 DELETE 하고(후보·작업 기록은 `on delete cascade`) 그림 파일(고른 그림, 후보와 AI 원본, 걷기 시트, 남은 사진)을 지운다. 되돌릴 수 없다.
  실수를 막으려고 두 단계다: 먼저 삭제한 것만 받는다. AI 가 만드는 중이면 거절한다 — 기록을 먼저 지우면 뒤늦게 저장된 파일이 주인 없이 남는다.
  파일은 DB 트랜잭션이 끝난 뒤 컨트롤러가 지운다. 기기 기록도 사라져서 그 하객은 새로 만들 수 있다.
- **보관 기간 (`RetentionCleanup`)**: 동의 문구대로 `app.retention.delete-at`(2027-05-01 00:00 KST, 예식 4월 10일 뒤)이 지나면
  **포트폴리오 활용에 동의하지 않은 캐릭터 + 관리자가 삭제한 캐릭터**(`findPurgeTargets`: `portfolioConsent = false or deleted = true`)의 그림 파일(후보·AI 원본·걷기 시트·남은 사진)을 저장소에서 지우고,
  DB 는 **소프트 삭제**한다 (만드는 중인 것까지, `purgeExpired`). 관리자가 삭제한 캐릭터는 포트폴리오에 동의했어도 다시 보일 일이 없어 같이 지운다. 포트폴리오에 동의했고 삭제되지 않은 캐릭터만 남는다:
  캐릭터·후보 행은 DELETE 하지 않고 남긴 채 이름·메시지·그림 경로를 null 로 비우고 `deleted` 를 켠다 (후보의 `image_key` 를 비우려고 V13 에서 null 을 허용했다).
  동의한 캐릭터는 남긴다. 매시간 확인하고 이미 지운 뒤에는 지울 파일이 없다. 파일은 DB 트랜잭션이 끝난 뒤 지운다. 웨딩 갤러리 사진은 하객 정보가 아니라 지우지 않는다.
- **갤러리 순서 (V9)**: `gallery_photo.position` (1부터). 하객 화면·관리자 모두 `position, id` 순으로 받는다. 새 사진은 맨 뒤(`max + 1`).
  V9 는 이미 올린 사진에 올린 순서(id)대로 1, 2, 3 … 을 매긴다. 순서 저장은 보낸 목록이 지금 사진들과 **정확히 같을 때만**(빠짐·추가·중복 없음) —
  다른 창에서 사진을 지우거나 올린 뒤의 오래된 목록으로 저장하면 자리가 꼬여서다. 바뀐 자리는 트랜잭션 끝에 변경 감지로 한꺼번에 저장된다.
- 하객 상한은 V7 에서 200 으로 낮췄다. 늘리려면 새 마이그레이션으로 `max_characters` 를 바꾼다.
