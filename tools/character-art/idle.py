"""신랑·신부 대기 애니메이션 시트 만들기 (4열 x 3행 = 12칸, 칸마다 192px).

AI 에게는 서로 다른 자세 몇 개만 한 장에 나란히 그려 받고 (자세 사이를 비워 달라고 요청),
첫 칸(서 있는 자세)은 고른 정지 그림을 그대로 쓴다 (신부. 신랑은 AI 첫 자세를 쓰고 정지 그림은 크기·위치·피부색 기준으로만). 칸마다 AI 가 다시 그리면 얼굴·크기가 조금씩 달라 떨려 보여서,
같은 자세는 같은 그림을 다시 쓰고 배치표(LAYOUT)로 12칸을 채운다.

    python tools/character-art/idle.py bride  # work/couple/newbride2.jpg + newbirde2act.jpg → bride-idle.webp
    python tools/character-art/idle.py groom  # work/couple/newgroom5.png + newgroom5act.jpg → groom-idle.webp

크기 맞추기: AI 의 첫 자세(정지 그림과 같은 자세)와 정지 그림의 머리 폭을 비교해 배율을 정하고, 모든 AI 자세를 그 배율로 줄인다.
위치 맞추기: 발은 칸 바닥에, 머리카락 꼭대기 부분(위 12%)의 가운데를 정지 그림과 같은 x 에 둔다 (손을 들어도 기준이 흔들리지 않게).
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

from convert import CHARACTER_SIZE, content_box, remove_background, resize

ROOT = Path(__file__).resolve().parent
WORK = ROOT / 'work' / 'couple'
ASSETS = ROOT.parents[2] / 'wedding-frontend' / 'apps' / 'guest-web' / 'src' / 'assets' / 'couple'

# S = 정지 그림, 숫자 = AI 그림의 몇 번째 자세 (1부터, 왼쪽에서)
CONFIG = {
    # 서 있기 → 부케 반쯤 들기 → 눈 감고 향기 맡기 → 내리기 (예전 신부와 같은 흐름)
    'bride': ('newbride2.jpg', 'newbirde2act.jpg', ['S', 'S', 'S', 'S', 2, 3, 3, 3, 3, 2, 'S', 'S'], 'bride-idle.webp'),
    # 서 있기 → 팔 들기 → 손 흔들기(바깥·안쪽 번갈아) → 내리기.
    # 신랑은 서 있는 칸도 AI 첫 자세(1)를 쓴다 (사용자 결정): 12칸이 모두 같은 AI 그림이라 얼굴·그림체가 끊김 없이 이어진다.
    # 정지 그림(newgroom5)은 크기·위치·피부색의 기준으로만 쓴다
    'groom': ('newgroom5.png', 'newgroom5act.jpg', [1, 1, 2, 3, 4, 3, 4, 3, 4, 2, 1, 1], 'groom-idle.webp'),
}
GAP = 12          # 자세 사이로 보는 빈 세로줄 최소 폭 (px)
HEAD_TOP = 0.30   # 머리 폭을 재는 범위: 키의 위 30%
HAIR_TOP = 0.12   # 가로 위치 기준: 키의 위 12% (머리카락만, 든 손이 닿지 않는 높이)


def split_poses(rgba: Image.Image) -> list[Image.Image]:
    """빈 세로줄(투명)로 나뉜 덩어리를 왼쪽부터 하나씩 잘라 낸다"""
    alpha = np.asarray(rgba.getchannel('A')) >= 16
    filled = alpha.any(axis=0)
    runs, start, empty = [], None, 0
    for x, f in enumerate(filled):
        if f:
            if start is None:
                start = x
            empty = 0
        elif start is not None:
            empty += 1
            if empty >= GAP:
                runs.append((start, x - empty + 1))
                start, empty = None, 0
    if start is not None:
        runs.append((start, len(filled)))
    poses = []
    for x0, x1 in runs:
        part = rgba.crop((x0, 0, x1, rgba.height))
        box = content_box(part)
        if box and (box[3] - box[1]) > rgba.height * 0.3:  # 작은 부스러기(잔여 얼룩)는 버린다
            poses.append(part.crop(box))
    return poses


def head_width(img: Image.Image) -> int:
    a = np.asarray(img.getchannel('A')) >= 16
    rows = a[: max(1, int(img.height * HEAD_TOP))]
    widths = [int(np.ptp(np.where(r)[0])) + 1 for r in rows if r.any()]
    return max(widths)


def hair_center(img: Image.Image) -> float:
    a = np.asarray(img.getchannel('A')) >= 16
    rows = a[: max(1, int(img.height * HAIR_TOP))]
    xs = [((np.where(r)[0].min() + np.where(r)[0].max()) / 2) for r in rows if r.any()]
    return float(np.mean(xs))


def place(img: Image.Image, scale: float, center_x: float) -> Image.Image:
    """scale 로 줄여 발을 칸 바닥에, 머리카락 가운데를 center_x 에 둔다 (칸 밖은 잘린다)"""
    w, h = max(1, round(img.width * scale)), max(1, round(img.height * scale))
    small = resize(img, w, h)
    cell = Image.new('RGBA', (CHARACTER_SIZE, CHARACTER_SIZE), (0, 0, 0, 0))
    cell.alpha_composite(small, (round(center_x - hair_center(img) * scale), CHARACTER_SIZE - h)) if h <= CHARACTER_SIZE else None
    return cell


def skin_mask(a: np.ndarray) -> np.ndarray:
    """피부로 보는 픽셀: 불투명하고, 밝고, 빨강 > 초록 > 파랑인 살구색 (옷·머리·볼터치의 진한 분홍은 빠진다)"""
    r, g, b, alpha = a[..., 0], a[..., 1], a[..., 2], a[..., 3]
    return (alpha > 200) & (r > 170) & (r > g + 15) & (g > b) & (g > 110)


def match_skin(poses: list[Image.Image], still: Image.Image) -> list[Image.Image]:
    """AI 자세의 피부색을 정지 그림 피부색에 맞춘다. AI 가 자세마다 피부를 조금 어둡고 붉게 그려서,
    정지 칸 ↔ 움직이는 칸이 바뀔 때 얼굴색이 깜빡였다 (신랑 G 가 8 차이). 피부 픽셀만 평균 차이만큼 옮긴다"""
    target = np.asarray(still).astype(float)
    target_mean = target[skin_mask(target)][:, :3].mean(0)
    first = np.asarray(poses[0]).astype(float)
    shift = target_mean - first[skin_mask(first)][:, :3].mean(0)  # 같은 자세(서 있기)끼리 비교한 차이
    print('  피부색 보정', shift.round(1))
    out = []
    for pose in poses:
        a = np.asarray(pose).astype(float)
        m = skin_mask(a)
        a[..., :3][m] = np.clip(a[..., :3][m] + shift, 0, 255)
        out.append(Image.fromarray(a.astype(np.uint8), 'RGBA'))
    return out


def build(name: str):
    still_file, poses_file, layout, out_name = CONFIG[name]
    still = remove_background(Image.open(WORK / still_file).convert('RGB'))
    still = still.crop(content_box(still))
    still_scale = min(1.0, CHARACTER_SIZE / still.width, CHARACTER_SIZE / still.height)
    still_center = CHARACTER_SIZE / 2 - still.width * still_scale / 2 + hair_center(still) * still_scale  # front() 와 같은 가운데 정렬

    poses = split_poses(remove_background(Image.open(WORK / poses_file).convert('RGB')))
    print(f'{name}: AI 자세 {len(poses)}개, 크기', [p.size for p in poses])
    poses = match_skin(poses, still)
    pose_scale = still_scale * head_width(still) / head_width(poses[0])  # 첫 자세의 머리 폭을 정지 그림과 같게
    print(f'  머리 폭: 정지 {head_width(still) * still_scale:.1f}px, AI 첫 자세 {head_width(poses[0]) * pose_scale:.1f}px'
          f' / 키: 정지 {still.height * still_scale:.0f}px, AI 첫 자세 {poses[0].height * pose_scale:.0f}px')

    cells = {'S': place(still, still_scale, still_center)}
    for i, pose in enumerate(poses, start=1):
        cells[i] = place(pose, pose_scale, still_center)

    sheet = Image.new('RGBA', (CHARACTER_SIZE * 4, CHARACTER_SIZE * 3), (0, 0, 0, 0))
    for i, key in enumerate(layout):
        sheet.alpha_composite(cells[key], ((i % 4) * CHARACTER_SIZE, (i // 4) * CHARACTER_SIZE))
    out = ASSETS / out_name
    sheet.save(out, 'WEBP', lossless=True)
    preview = Image.new('RGBA', sheet.size, (40, 34, 44, 255))
    preview.alpha_composite(sheet)
    preview.convert('RGB').save(WORK / f'{name}-idle.preview.png')
    print('  saved', out)


if __name__ == '__main__':
    for target in sys.argv[1:] or ['bride', 'groom']:
        build(target)
