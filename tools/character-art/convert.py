"""AI 로 만든 캐릭터 그림을 하객 화면 형식으로 바꾼다 (신랑·신부, 기본 캐릭터용).

서버의 ImagePostProcessor(Java)와 같은 순서와 규칙이다. 그래서 하객이 사진으로 만든 캐릭터와
크기, 위치(발이 바닥), 배경 처리가 같다. 축소 필터 구현이 Java 와 조금 달라 픽셀까지 같지는 않다.
Java 쪽 규칙을 바꾸면 여기도 같이 바꾼다.

    front : 정면 그림 1장   → 192x192 투명 PNG  (= ImagePostProcessor.candidate)
    sheet : 4열 x 3행 시트  → 768x576 투명 PNG  (칸마다 192x192, 행: 앞/옆/뒤)

사용법 (wedding-backend 폴더에서):
    python tools/character-art/convert.py front tools/character-art/work/groom-gemini.jpg tools/character-art/work/groom.png
    python tools/character-art/convert.py sheet tools/character-art/work/female-sheet.jpg tools/character-art/work/female-sprite.png

결과 옆에 2배로 키운 미리보기(*.preview.png)도 같이 만든다.
"""
import sys
from collections import deque
from pathlib import Path

import numpy as np
from PIL import Image

# 하객 화면은 캐릭터를 약 66px(화면 폭의 17%)로 그리고 화면 밀도가 3배라 실제로는 약 200픽셀이 보인다
CHARACTER_SIZE = 192
SPRITE_COLUMNS = 4
SPRITE_ROWS = 3
BACKGROUND_TOLERANCE = 90  # 배경색과 이 RGB 거리 안이면 배경. AI 그림은 배경색이 미세하게 흔들린다
ENCLOSED_TOLERANCE = 60    # 캐릭터 안에 갇힌 배경은 이 거리 안이면 지운다 (옷 색과 헷갈리지 않게 더 좁게)
SPILL_EDGE = 3             # 배경과 맞닿은 가장자리 폭(px). 이 안의 마젠타 번짐을 뺀다
SPILL_HUE_TOLERANCE = 40   # 빨강≈파랑 (차이가 이보다 작음)
SPILL_MIN = 20             # 그리고 둘 다 초록보다 이만큼 높으면 마젠타에 물든 픽셀
PREVIEW_SCALE = 2


def remove_background(img: Image.Image) -> Image.Image:
    """1) 테두리에서 시작해 배경색과 비슷한 픽셀을 따라가며(flood fill) 투명하게 만든다.
    2) 그래도 남은 픽셀 중 배경색과 아주 가까운 것(팔과 몸 사이처럼 갇힌 배경)도 지운다.
    3) 배경이 마젠타면 가장자리에 물든 마젠타 빛을 뺀다 (흰 베일 둘레의 연보라, 외곽선 둘레의 보라).
    배경색은 왼쪽 위 모서리 픽셀로 본다.
    """
    img = img.convert('RGBA')
    w, h = img.size
    px = img.load()
    background = px[0, 0]
    visited = bytearray(w * h)
    queue = deque()
    for x in range(w):
        queue.append((x, 0))
        queue.append((x, h - 1))
    for y in range(h):
        queue.append((0, y))
        queue.append((w - 1, y))

    while queue:
        x, y = queue.popleft()
        if x < 0 or y < 0 or x >= w or y >= h or visited[y * w + x]:
            continue
        visited[y * w + x] = 1
        if not is_background(px[x, y], background):
            continue
        px[x, y] = (0, 0, 0, 0)
        queue.extend(((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)))

    if background[3] < 16:
        return img  # 투명 배경이면 색으로 비교하지 않는다

    a = np.asarray(img).astype(int)
    rgb = a[..., :3]
    bg = np.array(background[:3])
    enclosed = (a[..., 3] >= 16) & (((rgb - bg) ** 2).sum(2) <= ENCLOSED_TOLERANCE ** 2)
    a[enclosed] = 0

    if is_magenta_tint(background, 100):
        a = remove_magenta_spill(a)
    return Image.fromarray(a.astype(np.uint8), 'RGBA')


def remove_magenta_spill(a: np.ndarray) -> np.ndarray:
    """가장자리(SPILL_EDGE px 안)의 "빨강≈파랑 > 초록" 픽셀에서 물든 양만큼 빨강·파랑을 빼고 그만큼 투명하게"""
    edge = a[..., 3] < 16
    for _ in range(SPILL_EDGE):  # 투명 영역을 한 칸씩 넓힌다 (상하좌우)
        grown = edge.copy()
        grown[1:, :] |= edge[:-1, :]
        grown[:-1, :] |= edge[1:, :]
        grown[:, 1:] |= edge[:, :-1]
        grown[:, :-1] |= edge[:, 1:]
        edge = grown
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    spill = np.minimum(r, b) - g
    target = edge & (a[..., 3] >= 16) & (np.abs(r - b) < SPILL_HUE_TOLERANCE) & (spill > SPILL_MIN)
    a = a.copy()
    a[..., 0] = np.where(target, r - spill, r)
    a[..., 2] = np.where(target, b - spill, b)
    a[..., 3] = np.where(target, a[..., 3] * (255 - spill) // 255, a[..., 3])
    return a


def is_magenta_tint(color, min_excess) -> bool:
    r, g, b = color[0], color[1], color[2]
    return abs(r - b) < SPILL_HUE_TOLERANCE and min(r, b) - g > min_excess


def is_background(pixel, background) -> bool:
    if pixel[3] < 16:
        return True  # 이미 투명
    if background[3] < 16:
        return False  # 배경이 투명이면 색은 비교하지 않는다 (어두운 외곽선이 지워지는 것 방지)
    return sum((pixel[i] - background[i]) ** 2 for i in range(3)) <= BACKGROUND_TOLERANCE ** 2


def content_box(img: Image.Image):
    """투명하지 않은 픽셀을 모두 감싸는 사각형 (left, top, right, bottom). 없으면 None"""
    return img.getchannel('A').point(lambda v: 255 if v >= 16 else 0).getbbox()


def resize(img: Image.Image, width: int, height: int) -> Image.Image:
    """줄일 때는 부드럽게(주변 픽셀을 섞어서), 키울 때는 최근접으로 (작은 도트가 흐려지지 않게)"""
    if img.size == (width, height):
        return img
    if width < img.width or height < img.height:
        # 투명도를 곱한 형식(RGBa)으로 섞어야 투명 픽셀의 검정이 섞여 검은 테두리가 생기지 않는다.
        # 서버처럼 절반씩 여러 번 줄인 뒤 마지막에 목표 크기로 맞춘다
        current = img.convert('RGBa')
        while current.width // 2 >= width and current.height // 2 >= height:
            current = current.resize((current.width // 2, current.height // 2), Image.BILINEAR)
        return current.resize((width, height), Image.BILINEAR).convert('RGBA')
    return img.resize((width, height), Image.NEAREST)


def fit_bottom_center(img: Image.Image, size: int, scale: float | None = None) -> Image.Image:
    """size x size 안에 비율을 유지해 넣는다. 가로는 가운데, 세로는 바닥 (하객 화면이 발 위치를 기준점으로 쓴다).
    이미 작으면 키우지 않는다. scale 을 주면 그 배율을 쓴다 (시트의 모든 칸을 같은 배율로 줄이기 위해)."""
    if scale is None:
        scale = min(1.0, size / img.width, size / img.height)
    w = max(1, round(img.width * scale))
    h = max(1, round(img.height * scale))
    canvas = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    canvas.paste(resize(img, w, h), ((size - w) // 2, size - h))
    return canvas


def front(src: Image.Image) -> Image.Image:
    """정면 그림 → 192x192. 서버의 ImagePostProcessor.candidate 와 같은 순서"""
    img = remove_background(src)
    box = content_box(img)
    if box is None:
        raise SystemExit('배경을 지우고 나니 캐릭터가 남지 않았어요. 배경이 단색(마젠타)인지 확인해 주세요.')
    return fit_bottom_center(img.crop(box), CHARACTER_SIZE)


def sheet(src: Image.Image) -> Image.Image:
    """4x3 시트 → 768x576.

    칸마다 따로 자르면 프레임마다 캐릭터 크기와 위치가 달라져 걸을 때 덜덜 떨린다.
    그래서 모든 칸의 캐릭터를 감싸는 공통 영역(칸 기준 좌표)을 구해 같은 위치로 자르고,
    같은 배율로 줄여 바닥에 붙인다.
    """
    img = remove_background(src)
    cell_w = img.width / SPRITE_COLUMNS
    cell_h = img.height / SPRITE_ROWS
    cells = [img.crop((round(c * cell_w), round(r * cell_h), round((c + 1) * cell_w), round((r + 1) * cell_h)))
             for r in range(SPRITE_ROWS) for c in range(SPRITE_COLUMNS)]

    boxes = [content_box(cell) for cell in cells]
    if any(b is None for b in boxes):
        empty = [i for i, b in enumerate(boxes) if b is None]
        raise SystemExit(f'빈 칸이 있어요 (0부터 센 칸 번호: {empty}). 4열 x 3행으로 그려졌는지 확인해 주세요.')
    left = min(b[0] for b in boxes)
    top = min(b[1] for b in boxes)
    right = max(b[2] for b in boxes)
    bottom = max(b[3] for b in boxes)
    scale = min(1.0, CHARACTER_SIZE / (right - left), CHARACTER_SIZE / (bottom - top))

    out = Image.new('RGBA', (CHARACTER_SIZE * SPRITE_COLUMNS, CHARACTER_SIZE * SPRITE_ROWS), (0, 0, 0, 0))
    for i, cell in enumerate(cells):
        frame = fit_bottom_center(cell.crop((left, top, right, bottom)), CHARACTER_SIZE, scale)
        out.paste(frame, ((i % SPRITE_COLUMNS) * CHARACTER_SIZE, (i // SPRITE_COLUMNS) * CHARACTER_SIZE))
    return out


def preview(img: Image.Image, cell: int | None = None) -> Image.Image:
    """체크무늬 배경 위에 키운 미리보기. cell 을 주면 그 간격(원본 px)으로 칸 경계선을 그린다"""
    big = img.resize((img.width * PREVIEW_SCALE, img.height * PREVIEW_SCALE), Image.NEAREST)
    board = Image.new('RGBA', big.size, (235, 235, 235, 255))
    tile = 16
    for y in range(0, big.height, tile):
        for x in range(0, big.width, tile):
            if (x // tile + y // tile) % 2:
                board.paste((205, 205, 205, 255), (x, y, x + tile, y + tile))
    board.alpha_composite(big)
    if cell:
        step = cell * PREVIEW_SCALE
        for x in range(step, big.width, step):
            board.paste((255, 80, 80, 255), (x - 1, 0, x + 1, big.height))
        for y in range(step, big.height, step):
            board.paste((255, 80, 80, 255), (0, y - 1, big.width, y + 1))
    return board


def main():
    if len(sys.argv) != 4 or sys.argv[1] not in ('front', 'sheet'):
        raise SystemExit(__doc__)
    mode, src_path, out_path = sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3])
    result = front(Image.open(src_path)) if mode == 'front' else sheet(Image.open(src_path))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    result.save(out_path)
    preview_path = out_path.with_name(out_path.stem + '.preview.png')
    preview(result, CHARACTER_SIZE if mode == 'sheet' else None).save(preview_path)
    print(f'saved {out_path} ({result.width}x{result.height})')
    print(f'saved {preview_path}')


if __name__ == '__main__':
    main()
