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
- `examples/` 에 4x3 걷기 시트 형식 예시가 있다 (지금은 없앤 임시 기본 캐릭터 그림을 8배로 키운 것).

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

## 하객 후보용 참고 그림 (`src/main/resources/generation/`)

하객 후보를 만들 때 사진과 같이 보내는 두 장 (`GeminiCandidateGenerator`, 백엔드 ARCHITECTURE 8장):

| 파일 | 역할 | 만든 방법 |
|---|---|---|
| `groom-body.png` | IMAGE 2 몸통 템플릿 — 하객은 이 몸에 얼굴·머리·옷만 바뀐다 | 신랑 대기 시트(`work/couple/groom-sprite.png`) 첫 칸 192px → 마젠타 바탕 → 2배 최근접(384px) → **좌우 반전** (하객은 신랑과 반대, 화면 왼쪽을 본다) |
| `bride-style.png` | IMAGE 3 그림체 참고 — 얼굴 그리는 방식만 | 신부 대기 시트 첫 칸, 같은 방법 (반전 없음) |

```python
from PIL import Image, ImageOps
cell = Image.open('work/couple/groom-sprite.png').convert('RGBA').crop((0, 0, 192, 192))
bg = Image.new('RGBA', (192, 192), (255, 0, 255, 255)); bg.alpha_composite(cell)
ImageOps.mirror(bg.convert('RGB').resize((384, 384), Image.NEAREST)).save('groom-body.png')
```

신랑·신부 그림을 바꾸면 이 두 장도 다시 만든다 (하객 그림체가 같이 바뀌므로 실제 후보를 몇 장 만들어 확인).

**버린 방법 — 특징 없는 회색 옷 템플릿**: 처음엔 예시 사이트 캐릭터를 자세 참고로 넣어 AI Studio 에서 "평범한 회색 옷 마네킹" 을 뽑아 템플릿으로 썼다.
생김새가 섞이지 않는 대신 결과가 템플릿처럼 밋밋하고 얼굴도 덜 닮아서 신랑·신부로 바꿨다. 예시 사이트 그림은 레포에 넣지 않았다.

## 2. 걷기 시트 4x3 (실험용)

형식: 4열(걷기 프레임) x 3행. 1행 앞모습(화면 쪽으로 걸음), 2행 옆모습(**오른쪽**을 보고 걸음), 3행 뒷모습.
왼쪽으로 걸을 때는 하객 화면이 옆모습을 좌우 반전해서 쓴다. `examples/*-sprite.preview.png` 참고.

두 가지 방법이 있다. 둘 다 해 보고 나은 쪽을 쓴다 (하객용 걷기 생성기를 무엇으로 할지 정하는 실험이기도 하다).

**A. Gemini (AI Studio, 1장 약 $0.03)**: 1단계에서 고른 정면 그림을 올리고 아래 프롬프트.
한 장 안에 12칸을 그리게 해서 프레임끼리 비슷하게 나오지만, 칸이 어긋나거나 캐릭터가 조금씩 달라질 수 있다.

```
Using this exact character, draw a walking sprite sheet as ONE image.
- A grid of 4 columns and 3 rows, all cells the same size, the character the same size in every cell.
- Row 1: walking toward the viewer (front view). Row 2: walking to the RIGHT (side view). Row 3: walking away (back view).
- The 4 columns are the walk cycle: standing, left foot forward, standing, right foot forward.
- Feet on the same baseline in every cell. Keep the same outfit, colors and pixel art style.
- Background: plain solid magenta (#FF00FF) everywhere. No grid lines, no borders, no text, no shadow.
```

**B. PixelLab (유료)**: 정면 픽셀 캐릭터를 방향별로 돌리고 걷기 애니메이션을 만드는 전용 도구다.
결과가 방향별 따로 나오면 4x3 한 장으로 이어 붙여야 한다 (필요하면 스크립트를 만든다).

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
