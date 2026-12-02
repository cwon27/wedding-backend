#!/bin/bash
# Stop hook: docs/ 문서의 sources 가 가리키는 파일이 바뀌었는데 docs/ 는 그대로면 Claude 에게 일을 돌려준다.
# 필요: bash, git (jq 불필요 — Windows Git Bash 에서도 돈다)
DOCS_DIR="${DOCS_DIR:-docs}"

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || exit 0
[ -d "$DOCS_DIR" ] || exit 0

# 이미 한 번 막았으면 다시 막지 않는다 (무한 루프 방지)
grep -q '"stop_hook_active"[[:space:]]*:[[:space:]]*true' && exit 0

changed=$(git status --porcelain | awk '{print $NF}')
[ -z "$changed" ] && exit 0
echo "$changed" | grep -q "^$DOCS_DIR/" && exit 0

# resource 는 문서 위치 기준 상대경로(../../src/x.ts) — 앞의 ../ 를 전부 떼고 저장소 기준으로 맞춘다
hits=""
for s in $(find "$DOCS_DIR" -name '*.md' -exec sed -n 's/.*resource: *\([^ ,}]*\).*/\1/p' {} + | sed 's#^\(\.\./\)*##' | sort -u); do
  echo "$changed" | grep -qF "$s" && hits="$hits $s"
done
[ -z "$hits" ] && exit 0

printf '{"decision":"block","reason":"%s/ 가 갱신되지 않았다. 변경된 문서화 대상:%s — 해당 문서 본문과 generated.at 을 갱신하고 %s/log.md 에 한 줄 남겨라."}\n' \
  "$DOCS_DIR" "$hits" "$DOCS_DIR"
