"""기본 캐릭터(여자, 남자) 임시 그림 만들기.

나중에 AI 로 만든 예쁜 그림으로 바꿀 때까지 쓰는 임시 도트 그림이다.
바꿀 때는 같은 이름, 같은 크기의 PNG 로 덮어쓰기만 하면 된다.

- character.png : 64x64 정면 정지 이미지 (만들기 창, 완료 화면)
- sprite.png    : 256x192 걷기 스프라이트시트. 4열(걷기 프레임) x 3행(앞, 옆, 뒤), 칸마다 64x64
                  옆모습은 오른쪽을 본다 (왼쪽으로 걸을 때는 하객 화면이 좌우 반전)

사용법 (wedding-backend 폴더에서): python tools/presets/make_placeholder_presets.py
"""
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[2] / 'src' / 'main' / 'resources' / 'presets'
SIZE = 64
SKIN = (242, 208, 181)
OUTLINE = (43, 32, 36)
CHEEK = (240, 160, 160)
SHOE = (40, 34, 40)

STYLES = {
    'female': dict(hair=(92, 58, 45), hair_long=True, top=(242, 155, 181), bottom=(242, 155, 181), dress=True,
                   accent=(255, 255, 255)),
    'male': dict(hair=(38, 38, 46), hair_long=False, top=(47, 59, 99), bottom=(38, 46, 78), dress=False,
                 accent=(250, 250, 250)),
}


def rect(d, x0, y0, x1, y1, color):
    """픽셀 좌표 (x0, y0) ~ (x1, y1) 를 칠한다 (끝 포함)"""
    d.rectangle((x0, y0, x1, y1), fill=color)


def draw_frame(style, view, step):
    """view: front | side | back, step: 0~3 (0, 2 = 서 있음, 1 = 왼발, 3 = 오른발)"""
    img = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    s = style
    stride = {0: 0, 1: 2, 2: 0, 3: -2}[step]
    bob = 1 if step in (1, 3) else 0            # 걸을 때 몸이 살짝 위아래로

    # 다리와 신발 (발이 아래쪽 끝 y=62 에 닿는다)
    if view == 'side':
        rect(d, 29 + stride, 50, 32 + stride, 60, s['bottom'] if not s['dress'] else SKIN)
        rect(d, 32 - stride, 50, 35 - stride, 60, s['bottom'] if not s['dress'] else SKIN)
        rect(d, 29 + stride, 60, 34 + stride, 62, SHOE)
        rect(d, 32 - stride, 60, 37 - stride, 62, SHOE)
    else:
        rect(d, 26, 50 - max(stride, 0), 30, 60 - max(stride, 0), s['bottom'] if not s['dress'] else SKIN)
        rect(d, 34, 50 - max(-stride, 0), 38, 60 - max(-stride, 0), s['bottom'] if not s['dress'] else SKIN)
        rect(d, 25, 60 - max(stride, 0), 30, 62 - max(stride, 0), SHOE)
        rect(d, 34, 60 - max(-stride, 0), 39, 62 - max(-stride, 0), SHOE)

    top_y = 30 - bob
    # 몸통
    if s['dress']:
        d.polygon([(23, top_y), (41, top_y), (45, 51 - bob), (19, 51 - bob)], fill=s['top'], outline=OUTLINE)
        rect(d, 23, top_y + 6, 41, top_y + 7, s['accent'])                  # 허리 리본
    else:
        rect(d, 22, top_y, 42, 50 - bob, s['top'])
        d.rectangle((22, top_y, 42, 50 - bob), outline=OUTLINE)
        if view == 'front':
            d.polygon([(29, top_y), (35, top_y), (32, top_y + 7)], fill=s['accent'])   # 셔츠 V
            rect(d, 31, top_y + 2, 33, top_y + 9, (160, 40, 60))                    # 넥타이
    # 팔
    arm = s['top'] if not s['dress'] else SKIN
    if view == 'side':
        rect(d, 30 - stride, top_y + 2, 33 - stride, top_y + 13, arm)
    else:
        rect(d, 18, top_y + 2, 21, top_y + 14 + (stride > 0), arm)
        rect(d, 43, top_y + 2, 46, top_y + 14 + (stride < 0), arm)

    # 머리
    hy = 8 - bob
    rect(d, 20, hy + 4, 44, hy + 22, SKIN)
    d.rectangle((20, hy + 4, 44, hy + 22), outline=OUTLINE)
    hair = s['hair']
    if view == 'back':
        rect(d, 19, hy + 1, 45, hy + 23, hair)                                # 뒤통수는 머리카락
        if s['hair_long']:
            rect(d, 19, hy + 20, 45, hy + 30, hair)
    else:
        rect(d, 19, hy + 1, 45, hy + 8, hair)                                 # 앞머리
        if view == 'front':
            rect(d, 19, hy + 8, 21, hy + 16, hair)
            rect(d, 43, hy + 8, 45, hy + 16, hair)
            if s['hair_long']:
                rect(d, 17, hy + 8, 21, hy + 30, hair)
                rect(d, 43, hy + 8, 47, hy + 30, hair)
            rect(d, 26, hy + 12, 27, hy + 15, OUTLINE)                       # 눈
            rect(d, 37, hy + 12, 38, hy + 15, OUTLINE)
            rect(d, 23, hy + 16, 25, hy + 17, CHEEK)
            rect(d, 39, hy + 16, 41, hy + 17, CHEEK)
            rect(d, 31, hy + 18, 33, hy + 18, OUTLINE)                       # 입
        else:  # side: 오른쪽을 본다
            rect(d, 19, hy + 8, 30, hy + 18, hair)
            if s['hair_long']:
                rect(d, 17, hy + 8, 27, hy + 30, hair)
            rect(d, 38, hy + 12, 39, hy + 15, OUTLINE)
            rect(d, 37, hy + 16, 39, hy + 17, CHEEK)
    return img


def main():
    for name, style in STYLES.items():
        folder = OUT / name
        folder.mkdir(parents=True, exist_ok=True)
        draw_frame(style, 'front', 0).save(folder / 'character.png')
        sheet = Image.new('RGBA', (SIZE * 4, SIZE * 3), (0, 0, 0, 0))
        for row, view in enumerate(('front', 'side', 'back')):
            for col in range(4):
                sheet.paste(draw_frame(style, view, col), (col * SIZE, row * SIZE))
        sheet.save(folder / 'sprite.png')
        print('saved', folder)


if __name__ == '__main__':
    main()
