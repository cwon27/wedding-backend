---
type: Log
---

# Log

<!-- 최신 날짜가 위. 한 줄에 무엇을, 어느 문서에, 근거가 무엇인지. -->

## 2026-12-02

* **Update**: [ARCHITECTURE](ARCHITECTURE.md), [Naming](conventions/naming.md) — 실패 이유(PHOTO_REJECTED / SERVICE_ERROR), 실패 후 다시 만들기(기기당 2번, `POST /me/retry`), 후보 칸별 생성·저장(빠진 칸만 재시도), 원본 사진 삭제 시점, V4 마이그레이션.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md), [Naming](conventions/naming.md) — 기본 캐릭터 API 경로 변경: `POST /preset` → `POST /api/characters`(JSON), `POST /me/preset` → `PUT /me/preset`. 실제 DB 로 V3 적용과 전체 흐름 확인.
* **Create**: [index](index.md), log, [Naming conventions](conventions/naming.md) — claude-template 의 문서 규칙을 이 레포에 맞춰 적용. 네이밍은 기존 코드(단수형 테이블 등)를 기준으로 썼다.
* **Update**: [ARCHITECTURE](ARCHITECTURE.md) — frontmatter(sources) 추가. 다시 만들기 제거, 기본 캐릭터(여자/남자) 추가를 반영 (V3 마이그레이션, `CharacterPreset`, `PresetAssets`, 새 API 3개).
