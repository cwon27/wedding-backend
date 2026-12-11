# 캐릭터 그림 만들기 (신랑·신부)

하객 캐릭터는 서버가 자동으로 만들지만, 신랑·신부는 한 번만 공들여 만들면 된다.
그래서 서버를 거치지 않고 **Google AI Studio 웹 화면(Gemini)** 에서 만들고, 이 폴더의 `convert.py` 로 하객 캐릭터와 같은 형식으로 바꾼다.

```
AI Studio (Gemini)            convert.py                         결과
정면 그림 1024px ──── front ──▶ 192x192 투명 PNG (발이 바닥)    ──▶ 신랑·신부 정지 그림
걷기 시트 4x3    ──── sheet ──▶ 768x576 투명 PNG (칸마다 192px) ──▶ 걷기 시트 실험용 (하객용 생성기 정하기)
```

신랑·신부는 걸어 다니지 않고 제자리에 서 있으므로(예시 방명록처럼) **정지 그림만** 만든다.

- **하객과 같은 프롬프트를 쓴다.** 그래야 정원에서 하객들과 그림체가 맞는다.
- 개인 사진과 중간 결과는 `work/` 폴더에 둔다. git 에 올라가지 않는다 (`.gitignore`). 신랑·신부 원본과 중간 결과는 `work/couple/` 에 모아 뒀다.

## 1. 정면 그림 (AI Studio)

1. [Google AI Studio](https://aistudio.google.com) 에서 **Nano Banana 2.1** 을 고른다 (서버와 같은 모델).
   설정: Aspect ratio 1:1, Resolution 1K, Output format Images only, Thinking level 기본값(Medium).
   이 모델은 무료로는 안 된다. Run 을 누르면 뜨는 창에서 **"Link your API key"** 로 우리 키를 연결하면
   선불 크레딧에서 1장 약 $0.03 씩 빠진다 (월 구독 쪽은 필요 없다).
2. 아래 프롬프트를 붙여 넣고, 신랑·신부는 사진을 같이 올린다.
3. 여러 번 만들어 보고 마음에 드는 한 장을 PNG 로 받아 `work/` 에 저장한다.

### 공통 (하객과 같은 프롬프트)

신랑·신부를 만들 때 쓴 **예전** 하객 프롬프트다. 지금 하객 후보는 신랑·신부 그림을 참고로 붙이는 `GeminiCandidateGenerator.PROMPT` 를 쓴다 (아래 "하객 후보용 참고 그림").

```
Turn the person in this photo into ONE cute chibi pixel art game character.
- Full body, standing upright, facing the viewer (front view), arms relaxed.
- 16-bit RPG sprite style like Stardew Valley: big head, small body (about 2.5 heads tall).
- Keep what makes them recognizable: hairstyle and hair color, glasses or accessories,
  skin tone, and the colors and style of their outfit.
- Crisp pixel art with clean dark outlines and a limited color palette. No anti-aliasing, no blur.
- Center the character with empty space around it.
- Background: plain solid magenta (#FF00FF) only. No shadow, no floor, no text, no other objects.
```

### 신랑 (사진 + 공통 프롬프트 뒤에 덧붙이기)

```
- This is the groom at his wedding: dress him in a classic black tuxedo with a white shirt and a black bow tie,
  and a small white flower on the chest, even if the photo shows different clothes.
```

### 신부 (사진 + 공통 프롬프트 뒤에 덧붙이기)

```
- This is the bride at her wedding: dress her in a white wedding gown and a short white veil,
  holding a small bouquet, even if the photo shows different clothes.
```

### 그림체 참고 그림을 같이 보낼 때 (신랑·신부)

사진(1번)과 그림체 참고 그림(2번)을 **이 순서로** 같이 올리고, 공통 프롬프트 + 신랑/신부 문장 뒤에 덧붙인다.
참고 그림은 마젠타 배경 위에 도트 캐릭터를 8배로 키워 둔 512px 그림이다 (`work/couple/style-reference-*.png`, git 에 안 올라감).

```
I am attaching two images.
- Image 1 is a photo of the real person. Use it ONLY for their face shape, hairstyle, hair color,
  glasses and skin tone.
- Image 2 is a STYLE REFERENCE only. Match its pixel art style as closely as possible:
  the same big square pixels (a tiny sprite about 32 pixels wide and 60 pixels tall, scaled up),
  thick black outlines, simple shading with few colors, a big head with large eyes,
  and the same body proportions (about 2 heads tall).
- Do NOT copy the face, hairstyle or identity of the character in image 2. Only copy its drawing style.
```

참고 그림은 다른 서비스가 만든 그림이고 실제 인물을 그린 것이라, **그림체를 맞추는 실험용으로만** 쓴다.
결과물이나 서버(하객 자동 생성)에는 넣지 않는다. 하객용 그림체 참고가 필요해지면, 우리가 만든 신랑·신부 그림을 참고 그림으로 쓴다.

### 잘 안 나올 때 덧붙이기

- 배경이 마젠타가 아니거나 그림자가 생김: `The background must be one flat color #FF00FF everywhere.`
- 일러스트처럼 부드러움: `Make it look like a game sprite scaled up: big square pixels.`
- 사진과 안 닮음: `Keep the same hairstyle, hair color and glasses as in the photo.`

## 하객용 참고 그림 (`src/main/resources/generation/`)

하객 캐릭터를 만들 때 AI 에 같이 보내는 세 장 (백엔드 ARCHITECTURE 8장):

| 파일 | 쓰는 곳 | 역할 | 만든 방법 |
|---|---|---|---|
| `body-template.png` | 후보 IMAGE 2 | 몸통 템플릿 — 하객은 이 몸에 얼굴·머리·옷만 바뀐다 | 신랑 대기 시트 첫 칸 → 마젠타 바탕 384px → **좌우 반전** → **머리(키의 위 42%)를 회색으로 비움** (외곽선은 남김) |
| `bride-style.png` | 후보 IMAGE 3 | 그림체 참고 — 도트 크기·외곽선·머리와 옷 명암 | 신부 대기 시트 첫 칸, 마젠타 바탕 384px (반전 없음) → **얼굴(위 40% 안의 피부)을 회색으로 비움** — 얼굴을 남기면 하객이 모두 신부 얼굴로 나온다 |
| `walk-poses.png` | 걷기 IMAGE 2 | 걷기 포즈 6개 (3x2, 960x640) — 첫 칸 정지 | 아래 "걷기 포즈 템플릿" |

```python
from PIL import Image, ImageOps
cell = Image.open('work/couple/groom-sprite.png').convert('RGBA').crop((0, 0, 192, 192))
bg = Image.new('RGBA', (192, 192), (255, 0, 255, 255)); bg.alpha_composite(cell)
ImageOps.mirror(bg.convert('RGB').resize((384, 384), Image.NEAREST)).save('work/ref-groom-mirrored.png')
# 그다음 칸 안 캐릭터의 위 42% 를 외곽선 2px 만 남기고 회색(150,150,155)으로 칠한다 → body-template.png
```

**머리를 비운 이유**: 신랑 얼굴이 있는 템플릿을 보냈더니 남자 하객이 신랑 얼굴로 나왔다. 프롬프트로 막는 것보다 템플릿에서 얼굴을 없애는 게 확실했다.

신랑·신부 그림을 바꾸면 이 그림들도 **같이 바꾼다** — 2026-12-08 새 신랑·신부(도트를 약하게 고친 그림)로 바꿨을 때, 도트가 굵은 예전 참고 그림을 두었더니
하객만 블록이 굵게 나왔다. 바꾸면 하객 그림체가 같이 바뀌므로 하객을 몇 명 다시 뽑아 확인한다.
머리를 비우는 높이는 고정 42% 대신 **목(키의 30~50% 사이에서 가장 좁은 줄)** 까지로 했다 (새 신랑은 39%). 원본은 대기 시트(`groom-idle.webp`, `bride-idle.webp`)의 첫 칸이다.
**방향 주의**: 새 신랑 대기 시트(newgroom5 기준)는 예전 신랑과 반대쪽을 보고 서 있어서, 몸통 템플릿은 **반전하지 않고** 그대로 쓴다.
기준은 "예전 `body-template.png` 와 같은 쪽 (가슴 꽃이 그림 오른쪽)" — 처음에 습관대로 반전했다가 반대 방향 템플릿이 들어갔다.
신랑·신부를 새로 뽑을 때는 하객과 같은 프롬프트·템플릿으로 뽑고(옷만 턱시도·드레스로), 정원에 세우는 용도로만 쓴다.

### 걷기 포즈 템플릿 (`walk-poses.png`)

사용자가 걸음 예시를 보며 고른 6포즈를 **우리 캐릭터로 AI 가 그린 결과**에서 뽑아 회색 실루엣으로 만든 것이다 (예시 사이트 그림은 레포에도 AI 에도 넣지 않는다).

1. 우리 캐릭터 한 명으로 걷기 시트를 만들고(포즈 고르기 → 다리만 다른 칸은 그 칸만 AI 로 다시 그림), 사용자가 12칸 배치를 정했다:
   `1행 정지·P2·P3·P5 / 2행 P6·P5·정지·G / 3행 P2·P3·P5·P6` → 서로 다른 포즈 6개 (정지, P2, P5, P6, G, P3).
2. 그 6칸을 후보와 같은 방향(왼쪽 보기)으로 뒤집고, 회색(160,160,165) + 어두운 외곽선 2px 실루엣으로 바꾼 뒤, 머리(위 42%)를 회색으로 비운다.
3. 3x2, 칸마다 320px, 키 272px 로 바닥에 맞춰 놓는다.

4. (2026-12-11) `walk_poses.py` 로 **6칸의 머리·몸통·팔을 모두 첫 칸과 똑같이** 바꾸고 다리만 남겼다. 윗옷의 글자 얼룩도 지웠다.
   예전 템플릿은 칸마다 팔과 몸통 기울기가 달라서 AI 가 그것까지 따라 그려 상체가 흔들렸다. 예전 템플릿은 git 이력에 있다 (`fc64a8a` 까지).

배치 순서는 백엔드 `ImagePostProcessor.WALK_LAYOUT` 과 같아야 한다 (템플릿 칸 번호 = AI 칸 번호).
**포즈를 바꾸면 이 그림과 `WALK_LAYOUT` 을 같이 바꾼다.**

**버린 방법 — 특징 없는 회색 옷 템플릿**: 처음엔 예시 사이트 캐릭터를 자세 참고로 넣어 AI Studio 에서 "평범한 회색 옷 마네킹" 을 뽑아 템플릿으로 썼다.
생김새가 섞이지 않는 대신 결과가 템플릿처럼 밋밋하고 얼굴도 덜 닮아서 신랑·신부로 바꿨다. 예시 사이트 그림은 레포에 넣지 않았다.

## 2. 걷기 시트

하객 걷기 시트는 이제 서버가 만든다 (`GeminiSpriteSheetGenerator` → `WalkSheetAssembler`, 백엔드 ARCHITECTURE 8장).
예전에 여기 적었던 "앞/옆/뒤 방향 4x3 시트를 AI Studio 에서 만들기" 는 칸마다 다른 사람처럼 나와서 버렸다 (예시 그림도 지웠다).
신랑·신부 대기 시트(`work/couple/*-sprite.png`)를 만들 때 쓴 `convert.py sheet` 는 아래 3 에 그대로 남겨 둔다.

## 2-1. 신랑·신부 대기 애니메이션 (idle.py, 2026-12-08)

신랑·신부를 부드러운 도트 그림체로 다시 만들면서 대기 시트도 새로 만들었다. 12칸을 AI 에게 통째로 그려 달라고 하면
칸마다 얼굴·크기가 조금씩 달라 떨려 보여서(예전 시트는 어색한 칸을 손으로 바꿔 넣었다), 이렇게 바꿨다.

1. AI Studio(16:9, 2K)에 고른 정지 그림을 주고 **서로 다른 자세 몇 개만 한 줄로** 그려 받는다 (자세 사이를 비워 달라고 요청).
   - 신부 `newbirde2act.jpg`: 서 있기 / 부케 반쯤 들기 / 눈 감고 향기 맡기
   - 신랑 `newgroom5act.jpg`: 서 있기 / 팔 들기 / 손 흔들기(바깥으로 기움) / 손 흔들기(안쪽으로 기움)
2. `python tools/character-art/idle.py bride groom`
   - 빈 세로줄로 자세를 잘라 내고, 신부의 서 있는 칸은 **고른 정지 그림을 그대로** 쓴다 (`newbride2.jpg`). 신랑은 서 있는 칸도 AI 첫 자세를 써서 12칸이 한 그림에서 나온다 (사용자 결정, `newgroom5.png` 는 크기·위치·피부색 기준으로만).
   - AI 첫 자세와 정지 그림의 머리 폭으로 배율을 정해 모든 자세를 같은 배율로 줄이고, 발은 칸 바닥에, 머리카락 위쪽 가운데를 같은 x 에 둔다.
   - **피부색 맞추기**: AI 는 자세마다 피부를 조금 어둡고 붉게 그려서(신랑 G 가 8 차이) 서 있는 칸 ↔ 움직이는 칸이 바뀔 때 얼굴색이 깜빡였다.
     같은 자세(서 있기)끼리 피부 평균색 차이를 재서 AI 자세들의 피부 픽셀만 그만큼 옮긴다 (`match_skin`, 옷·머리·진한 볼터치는 제외).
   - 배치표(`CONFIG`)대로 12칸에 늘어놓아 하객 화면 `assets/couple/*-idle.webp` 로 바로 저장한다. 같은 자세는 같은 그림을 다시 쓰니 떨림이 없다.

머리 크기·외곽선처럼 AI 가 숫자대로 못 고치는 부분은 직접 고쳤다: 신랑 머리 90% 줄이기(`newgroom3`, 목이 가장 가는 줄 위를 턱 기준으로 축소),
피부 둘레 적갈색 외곽선을 검정으로(`newgroom4`). 사용자가 그림판으로 손본 최종 정지 그림이 `newgroom5.png`.

## 3. 형식 바꾸기 (convert.py)

`wedding-backend` 폴더에서:

```bash
python tools/character-art/convert.py front tools/character-art/work/couple/groom-gemini.png tools/character-art/work/couple/groom.png
python tools/character-art/convert.py sheet tools/character-art/work/couple/groom-sheet-gemini.png tools/character-art/work/couple/groom-sprite.png
```

결과 옆에 2배로 키운 `*.preview.png` 가 생긴다. 체크무늬 위라 투명한 곳과 테두리를 확인하기 쉽다.

- `front`: 서버의 `ImagePostProcessor.candidate` 와 같은 순서와 규칙 (축소 필터 구현만 조금 달라 픽셀까지 같지는 않다).
  배경 지우기 → 갇힌 배경 지우기 → 가장자리 마젠타 번짐 빼기 → 캐릭터만 자르기 → 192x192 바닥 가운데로 부드럽게 축소.
  64px 진짜 도트로 줄이면 AI 그림의 얼굴이 깨져서, 휴대폰 화면 밀도에 맞는 192px 로 AI 그림이 그대로 작아진 모습을 만든다.
  JPG 로 받은 그림도 된다 (가장자리 번짐은 3번이 처리).
- `sheet`: 배경을 지운 뒤 12칸으로 나누고, 모든 칸을 **같은 크기·같은 배율**로 맞춘다.
  - AI 는 칸 간격을 고르게 그리지 않는다(위 여백이 크고 아래로 쏠리는 등). 그래서 똑같이 4x3 으로 자르지 않고,
    **캐릭터 사이의 빈 배경을 찾아** 실제 캐릭터 위치로 칸을 나눈다 (`find_cells`).
  - 칸 안 위치도 제각각이라 **캐릭터의 발(맨 아래 10%)의 가운데**를 기준점으로 모든 칸을 같은 크기로 자른다.
    팔을 뻗거나 부케를 들어도 발은 그대로라, 재생할 때 떨리지 않는다.
  - AI 는 줄마다 캐릭터 크기도 조금씩 다르게 그린다 (신부 시트 첫 줄이 약 6% 작았다). 그대로 두면 커졌다 작아졌다 하므로,
    칸마다 **머리 꼭대기~발 높이를 가장 큰 칸에 맞춰** 늘린 뒤 자른다.
    그래서 손이나 부케가 머리 위로 올라가는 동작에는 쓰면 안 된다 (그 칸만 작게 줄어든다).
- 규칙은 `docs/ARCHITECTURE.md` 의 "후처리: ImagePostProcessor" 와 같다. Java 쪽 규칙을 바꾸면 여기도 같이 바꾼다.

## 4. 적용

- **신랑·신부**: 정지 그림(192px)만 쓴다. 아직 넣을 기능이 없다. 그림을 먼저 만들어 두고, 화면 어디에 어떻게 세울지는 그다음에 정한다.
