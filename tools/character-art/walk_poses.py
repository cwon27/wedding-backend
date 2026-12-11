"""걷기 포즈 템플릿의 상체를 모두 같게 만든다: 첫 칸(정지)의 머리·몸통·팔을 6칸에 똑같이 쓰고, 다리만 각 포즈 것을 쓴다.

    python tools/character-art/walk_poses.py <예전 walk-poses.png> <저장할 파일>

예전 템플릿은 칸마다 팔과 몸통 기울기가 달랐고 AI 가 그것까지 따라 그려서, 걸을 때 상체 그림의 절반이 칸마다 바뀌었다 (2026-12-11).
"""
import sys

import numpy as np
from PIL import Image

CELL = 320
WAIST = 214      # 윗옷 끝 (칸 안 y). 이 아래가 다리
BELT_END = 232   # 예전 포즈의 윗옷 끝 선이 여기까지 내려와 있다 → 이 사이는 첫 칸의 바지로 덮어 선이 두 줄이 되지 않게
HANDS_END = 250  # 손끝. 여기까지는 다리 자리(바지 폭)만 포즈 것을 쓴다
MAGENTA = np.array([255, 0, 255])
GRAY = np.array([160, 160, 165])


def main(source, target):
    sheet = np.array(Image.open(source).convert('RGB'))
    cells = [sheet[r * CELL:(r + 1) * CELL, c * CELL:(c + 1) * CELL] for r in range(2) for c in range(3)]
    still = cells[0]
    left, right = 127, 200  # 첫 칸의 바지 폭 (허리)
    # 윗옷의 글자 얼룩을 지운다 (AI 가 글자로 알고 따라 그릴 수 있다)
    still = still.copy()
    still[168:198, 136:189] = GRAY
    out = sheet.copy()
    out[:CELL, :CELL] = still
    for i, pose in enumerate(cells):
        if i == 0:
            continue
        cell = np.full_like(still, MAGENTA)
        # 다리: 허리 ~ 손끝 높이는 바지 폭 안쪽만(포즈의 손이 섞이지 않게), 그 아래는 전부
        cell[WAIST:HANDS_END, left - 6:right + 7] = pose[WAIST:HANDS_END, left - 6:right + 7]
        cell[HANDS_END:] = pose[HANDS_END:]
        cell[WAIST:BELT_END] = still[WAIST:BELT_END]
        # 다리 앞에 겹쳐 있던 포즈의 손 선
        thigh = cell[BELT_END:HANDS_END, 178:right + 1]
        if i == 1:
            thigh[:] = GRAY
        # 상체: 첫 칸 그대로. 허리 아래로 내려온 손은 바지 바깥쪽에만 있다
        cell[:WAIST] = still[:WAIST]
        for part in (slice(0, left), slice(right + 1, CELL)):
            hand = np.abs(still[WAIST:HANDS_END, part].astype(int) - MAGENTA).sum(2) > 60
            cell[WAIST:HANDS_END, part][hand] = still[WAIST:HANDS_END, part][hand]
        # 오른손과 바지 사이 경계선: 다리를 덮으면서 끊기거나 예전 선이 남는다 → 남은 가로선을 지우고 첫 칸의 손 테두리를 그대로 얹는다
        cell[BELT_END:BELT_END + 4, 178:192] = GRAY
        line = (slice(WAIST + 8, HANDS_END - 9), slice(190, 218))
        dark = still[line].max(2) < 80
        cell[line][dark] = still[line][dark]
        # 손 아래에 떨어져 남은 예전 포즈의 손 조각
        if i == 2:
            cell[HANDS_END - 10:HANDS_END - 2, 200:212] = MAGENTA
        r, c = divmod(i, 3)
        out[r * CELL:(r + 1) * CELL, c * CELL:(c + 1) * CELL] = cell
    Image.fromarray(out).save(target)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
