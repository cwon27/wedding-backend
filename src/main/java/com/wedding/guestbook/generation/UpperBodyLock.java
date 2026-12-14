package com.wedding.guestbook.generation;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 걷는 칸의 얼굴과 상체를 정지 칸 그림으로 고정하고, 다리만 그 포즈 것을 쓴다.
 *
 * <p>AI 는 상체를 똑같이 그리라고 하면 팔·손 위치까지 거의 같게 그리지만, 칸마다 머리를 6~10% 크게 그리거나 옷 주름이 조금씩 다르다.
 * 그대로 재생하면 걸을 때마다 상체 그림의 절반이 바뀌어 어수선했다 (2026-12-11, 운영 하객 11명).
 *
 * <ol>
 * <li><b>몸통으로 맞추기</b>: 몸통 띠(키의 46~62%)가 정지 칸과 가장 비슷해지는 배율·위치를 찾는다.
 *     머리로 맞추면 머리를 크게 그린 칸의 몸이 작아진다.
 * <li><b>다리 길이</b>: 몸통 띠 아래를 바닥까지 세로로 늘리거나 줄인다.
 * <li><b>잇는 선</b>: 키의 58~80% 에서 두 그림이 가장 비슷한 곳을 따라 왼쪽에서 오른쪽으로 이어지는 선을 찾아(최소 비용 경로)
 *     위는 정지 칸, 아래는 포즈를 쓴다. 일직선으로 자르면 손과 허리에 이음매가 보였다.
 * <li><b>손</b>: 짧은 소매면 선이 손목을 지나가서, 팔은 정지 칸인데 손은 포즈 것이 되어 손이 오르내리고 팔 길이가 달라 보였다.
 *     포즈에서 손을 지우고 정지 칸의 손을 얹는다. 선을 손 아래로 돌리면 손 옆의 치마·바지 외곽선이 끊겼다.
 * </ol>
 * 몸통이 정지 칸과 많이 다르면(AI 가 다른 옷·자세로 그림) 억지로 잇지 않고 null 을 돌려준다.
 */
final class UpperBodyLock {

	private static final double TORSO_FROM = 0.46;
	private static final double TORSO_TO = 0.62;
	private static final double SEAM_FROM = 0.58;
	private static final double SEAM_TO = 0.80;
	/** 몸통 띠의 평균 색 차이(R+G+B+투명도, 캐릭터가 있는 점만)가 이보다 크면 다른 그림으로 본다. 실제 하객 11명은 16 ~ 102(점퍼를 짧게 그린 칸), 옷 색이 다르면 142 이상 */
	private static final double MAX_TORSO_DIFFERENCE = 120;
	/** 몸통 띠의 평균 색(R+G+B)이 이보다 다르면 다른 옷으로 본다. 위 값만으로는 "같은 점퍼를 짧게 그린 칸"(102)과 "빨강 옷과 주황 옷"(112)을 가르기 어렵다 */
	private static final double MAX_COLOR_DIFFERENCE = 60;
	/** 듬성듬성 훑은 뒤 꼼꼼히 다시 잴 자리의 수 */
	private static final int ROUGH_KEPT = 5;
	/** 잇는 선이 한 칸 옆으로 갈 때 위아래로 움직일 수 있는 최대 칸 수와 그 비용 */
	private static final int SEAM_STEP = 3;
	private static final double SEAM_STEP_COST = 3;
	/** 똑같이 비슷하면 아래쪽에서 잇는다: 윗옷 밑단까지 정지 칸이 되어, 밑단을 짧게 그린 칸에서도 오르내리지 않는다 */
	private static final double SEAM_HEIGHT_COST = 3;

	/** 손으로 보는 피부색 덩어리: 위 끝이 이보다 위, 아래 끝이 이보다 위 (키의 비율). 맨다리·베이지 바지는 더 아래까지 이어져서 빠진다 */
	private static final double HAND_TOP_ABOVE = 0.74;
	private static final double HAND_BOTTOM_ABOVE = 0.84;
	/** 손의 최대 폭. 이보다 넓은 피부색은 베이지 옷이다 */
	private static final double HAND_MAX_WIDTH = 0.25;
	/**
	 * 포즈의 손은 정지 칸의 손(을 이만큼, 키의 비율로 넓힌 곳)과 절반 이상 겹친다. 아니면 베이지 바지 조각이다 —
	 * 뒤쪽 허벅지를 손으로 보고 지워 세로 줄무늬가 남은 하객이 있었다 (2026-12-11 운영)
	 */
	private static final double HAND_MOVE = 0.005;
	/** 외곽선 두께 */
	private static final double OUTLINE = 0.011;

	private UpperBodyLock() {
	}

	/**
	 * @param still 정지 칸. 투명 바탕, 발이 그림 바닥, 완성된 크기
	 * @param pose  걷는 포즈 원본. 캐릭터만 잘라 낸 것, still 과 같은 쪽을 본다
	 * @param scale 정지 포즈 원본을 still 크기로 줄인 배율 (이 근처에서 찾는다)
	 * @return still 과 같은 크기. 이을 수 없으면 null
	 */
	static BufferedImage apply(BufferedImage still, BufferedImage pose, double scale) {
		int w = still.getWidth();
		int h = still.getHeight();
		int[][] target = premultiplied(still);
		int torsoTop = (int) (h * TORSO_FROM);
		int torsoBottom = (int) (h * TORSO_TO);

		int filled = 0; // 캐릭터가 있는 점만 센다. 빈 배경까지 세면 옷 색이 전혀 달라도 평균이 작게 나온다
		for (int y = torsoTop; y < torsoBottom; y++) {
			for (int x = 0; x < w; x++) {
				filled += (target[y][x] >>> 24) > 128 ? 1 : 0;
			}
		}
		if (filled < 9) {
			return null;
		}

		// 먼저 듬성듬성(크기 2%, 위치 2px 간격, 점은 3칸마다) 훑어 가까운 곳을 찾고, 그 둘레만 모든 점으로 꼼꼼히 잰다.
		// 듬성듬성 잰 1등이 진짜 1등이 아닐 수 있어 크기마다 가장 좋은 자리를 남기고 그중 상위 ROUGH_KEPT 개를 다시 잰다.
		// 모든 경우를 다 재면 시트 한 장에 3초(개발 PC)가 걸려 하객이 그만큼 더 기다렸다
		List<Fit> roughs = new ArrayList<>();
		int range = Math.max(4, h / 16);
		for (int step = -12; step <= 12; step += 2) {
			int[][] pixels = premultiplied(scaled(pose, scale, step));
			int center = (w - pixels[0].length) / 2;
			Fit rough = new Fit(Double.MAX_VALUE, step, 0, 0);
			for (int dy = -h / 8; dy <= h / 12; dy += 2) {
				for (int dx = center - range; dx <= center + range; dx += 2) {
					double d = difference(target, pixels, torsoTop, torsoBottom, dx, dy, 3, filled / 9, rough.difference);
					if (d < rough.difference) {
						rough = new Fit(d, step, dx - center, dy);
					}
				}
			}
			roughs.add(rough);
		}
		roughs.sort(Comparator.comparingDouble(Fit::difference));
		double best = Double.MAX_VALUE;
		BufferedImage bestImage = null;
		int bestX = 0;
		int bestY = 0;
		for (Fit rough : roughs.subList(0, ROUGH_KEPT)) {
			for (int step = rough.step - 1; step <= rough.step + 1; step++) {
				BufferedImage scaled = scaled(pose, scale, step);
				int[][] pixels = premultiplied(scaled);
				int center = (w - scaled.getWidth()) / 2;
				for (int dy = rough.dy - 3; dy <= rough.dy + 3; dy++) {
					for (int dx = center + rough.dx - 3; dx <= center + rough.dx + 3; dx++) {
						double d = difference(target, pixels, torsoTop, torsoBottom, dx, dy, 1, filled, best);
						if (d < best) {
							best = d;
							bestImage = scaled;
							bestX = dx;
							bestY = dy;
						}
					}
				}
			}
		}
		if (bestImage == null || best > MAX_TORSO_DIFFERENCE) {
			return null;
		}
		double color = averageColorDifference(target, premultiplied(bestImage), torsoTop, torsoBottom, bestY);
		if (color > MAX_COLOR_DIFFERENCE) {
			return null;
		}
		BufferedImage legs = stretchLegs(bestImage, bestX, bestY, torsoBottom, w, h);
		boolean[][] stillHands = hands(still, null);
		int[][] before = premultiplied(legs);
		eraseHands(legs, stillHands);
		BufferedImage out = join(still, target, legs);
		pasteHands(out, still, stillHands);
		fillSlits(out, target, before);
		return out;
	}

	/** 훑어 찾은 자리: 배율(scale 에서 몇 %), 가운데에서 가로로 벗어난 양, 세로 위치 */
	private record Fit(double difference, int step, int dx, int dy) {
	}

	private static BufferedImage scaled(BufferedImage pose, double scale, int step) {
		double k = scale * (1 + step / 100.0);
		return ImagePostProcessor.resize(pose, Math.max(1, (int) Math.round(pose.getWidth() * k)),
				Math.max(1, (int) Math.round(pose.getHeight() * k)));
	}

	/** 몸통 띠 안의 평균 색 차이. stride 칸마다 한 점만 잰다. 이미 limit 를 넘으면 그만 잰다 */
	private static double difference(int[][] target, int[][] pose, int from, int to, int dx, int dy, int stride, int count,
			double limit) {
		int w = target[0].length;
		int poseWidth = pose[0].length;
		long sum = 0;
		for (int y = from; y < to; y += stride) {
			int py = y - dy;
			for (int x = 0; x < w; x += stride) {
				int px = x - dx;
				int other = py < 0 || py >= pose.length || px < 0 || px >= poseWidth ? 0 : pose[py][px];
				sum += colorDistance(target[y][x], other);
			}
			if (sum > limit * count) {
				return Double.MAX_VALUE;
			}
		}
		return (double) sum / count;
	}

	private static double averageColorDifference(int[][] target, int[][] pose, int from, int to, int dy) {
		double[] a = averageColor(target, from, to);
		double[] b = averageColor(pose, from - dy, to - dy);
		return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
	}

	private static double[] averageColor(int[][] img, int from, int to) {
		double[] sum = new double[3];
		int count = 0;
		for (int y = Math.max(0, from); y < Math.min(img.length, to); y++) {
			for (int argb : img[y]) {
				if (argb >>> 24 > 128) {
					sum[0] += (argb >> 16) & 0xFF;
					sum[1] += (argb >> 8) & 0xFF;
					sum[2] += argb & 0xFF;
					count++;
				}
			}
		}
		for (int i = 0; i < 3; i++) {
			sum[i] /= Math.max(1, count);
		}
		return sum;
	}

	/** 포즈를 제자리에 놓고, splitY 아래(다리)를 바닥까지 세로로 늘리거나 줄인다 */
	private static BufferedImage stretchLegs(BufferedImage pose, int dx, int dy, int splitY, int w, int h) {
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		int cut = Math.max(1, Math.min(pose.getHeight() - 1, splitY - dy));
		BufferedImage lower = ImagePostProcessor.resize(pose.getSubimage(0, cut, pose.getWidth(), pose.getHeight() - cut),
				pose.getWidth(), h - splitY);
		Graphics2D g = out.createGraphics();
		g.drawImage(pose.getSubimage(0, 0, pose.getWidth(), cut), dx, splitY - cut, null);
		g.drawImage(lower, dx, splitY, null);
		g.dispose();
		return out;
	}

	/** 두 그림이 가장 비슷한 곳을 따라 잇는다: 선 위는 still, 아래는 legs */
	private static BufferedImage join(BufferedImage still, int[][] target, BufferedImage legs) {
		int w = still.getWidth();
		int h = still.getHeight();
		int[][] other = premultiplied(legs);
		int from = (int) (h * SEAM_FROM);
		int rows = (int) (h * SEAM_TO) - from;
		double[] cost = new double[rows];
		int[][] cameFrom = new int[w][rows];
		for (int x = 0; x < w; x++) {
			double[] next = new double[rows];
			for (int r = 0; r < rows; r++) {
				double min = x == 0 ? 0 : Double.MAX_VALUE;
				for (int t = -SEAM_STEP; x > 0 && t <= SEAM_STEP; t++) {
					if (r + t >= 0 && r + t < rows && cost[r + t] + Math.abs(t) * SEAM_STEP_COST < min) {
						min = cost[r + t] + Math.abs(t) * SEAM_STEP_COST;
						cameFrom[x][r] = r + t;
					}
				}
				next[r] = min + colorDistance(target[from + r][x], other[from + r][x]) + (rows - r) * SEAM_HEIGHT_COST;
			}
			cost = next;
		}
		int row = 0;
		for (int r = 1; r < rows; r++) {
			row = cost[r] < cost[row] ? r : row;
		}
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int x = w - 1; x >= 0; x--) {
			for (int y = 0; y < h; y++) {
				out.setRGB(x, y, y < from + row ? still.getRGB(x, y) : legs.getRGB(x, y));
			}
			row = cameFrom[x][row];
		}
		return out;
	}

	/** 포즈의 손 가운데 정지 칸의 손 밖으로 나온 부분을 외곽선째 지운다. 지운 자리는 같은 열의 바로 아래 점으로 채운다 (옷이면 옷, 빈 곳이면 투명) */
	private static void eraseHands(BufferedImage legs, boolean[][] stillHands) {
		int w = legs.getWidth();
		int h = legs.getHeight();
		boolean[][] hands = hands(legs, grow(stillHands, (int) Math.round(h * HAND_MOVE)));
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				hands[y][x] &= !stillHands[y][x];
			}
		}
		boolean[][] erase = grow(hands, outline(h));
		for (int y = h - 2; y >= 0; y--) {
			for (int x = 0; x < w; x++) {
				if (erase[y][x] && !stillHands[y][x]) {
					legs.setRGB(x, y, legs.getRGB(x, y + 1));
				}
			}
		}
	}

	/** 정지 칸의 손을 얹는다: 손, 손 둘레의 어두운 외곽선, 손과 잇는 선 사이의 소매·손목시계. 옆의 옷은 얹지 않는다 (포즈의 옷 외곽선이 끊긴다) */
	private static void pasteHands(BufferedImage out, BufferedImage still, boolean[][] hands) {
		int w = still.getWidth();
		int h = still.getHeight();
		boolean[][] touching = grow(hands, 1); // 피부와 외곽선이 섞인 중간색
		boolean[][] around = grow(hands, outline(h) + 1);
		int[] bottoms = new int[w]; // 열마다 손의 맨 아래 줄 (손이 없으면 -1)
		for (int x = 0; x < w; x++) {
			bottoms[x] = h - 1;
			while (bottoms[x] >= 0 && !hands[bottoms[x]][x]) {
				bottoms[x]--;
			}
		}
		// 손 바깥쪽(몸 반대편)은 손 높이까지 통째로: 팔 밖으로 튀어나온 손목시계·팔찌가 잘리지 않게
		fillOutside(bottoms, 0, 1);
		fillOutside(bottoms, w - 1, -1);
		for (int x = 0; x < w; x++) {
			for (int y = (int) (h * SEAM_FROM); y < h; y++) {
				if (y <= bottoms[x] || touching[y][x] || around[y][x] && dark(still.getRGB(x, y))) {
					out.setRGB(x, y, still.getRGB(x, y));
				}
			}
		}
	}

	/** 포즈의 손을 지운 자리가 손과 옷 사이의 가는 틈으로 남으면 옆의 어두운 점(외곽선)으로 메운다. 두 그림 모두 원래 비어 있던 곳은 둔다 */
	private static void fillSlits(BufferedImage out, int[][] still, int[][] pose) {
		int w = out.getWidth();
		int h = out.getHeight();
		for (int y = (int) (h * SEAM_FROM); y < h * HAND_BOTTOM_ABOVE; y++) {
			int last = -1; // 마지막으로 본 캐릭터 점
			for (int x = 0; x < w; x++) {
				if (out.getRGB(x, y) >>> 24 <= 128) {
					continue;
				}
				if (last >= 0 && x - last - 1 <= outline(h) + 1) {
					int left = out.getRGB(last, y);
					int right = out.getRGB(x, y);
					for (int gap = last + 1; gap < x; gap++) {
						if (still[y][gap] >>> 24 > 128 || pose[y][gap] >>> 24 > 128) {
							out.setRGB(gap, y, dark(left) ? left : right);
						}
					}
				}
				last = x;
			}
		}
	}

	/** 그림 가장자리(edge)에서 첫 손까지의 빈 열을 그쪽 손의 맨 아래 줄로 채운다. 그쪽 절반에 손이 없으면 그대로 */
	private static void fillOutside(int[] bottoms, int edge, int direction) {
		int half = bottoms.length / 2;
		int first = 0;
		while (first < half && bottoms[edge + first * direction] < 0) {
			first++;
		}
		int lowest = -1;
		for (int i = first; i < half; i++) {
			lowest = Math.max(lowest, bottoms[edge + i * direction]);
		}
		for (int i = 0; i < first && lowest >= 0; i++) {
			bottoms[edge + i * direction] = lowest;
		}
	}

	/**
	 * 맨살 팔과 손이 있는 점
	 *
	 * @param near 손이 있을 만한 곳. 덩어리의 절반 이상이 이 안에 있어야 손으로 본다. null 이면 따지지 않는다
	 */
	private static boolean[][] hands(BufferedImage img, boolean[][] near) {
		int w = img.getWidth();
		int h = img.getHeight();
		int from = (int) (h * TORSO_FROM); // 목·얼굴과 섞이지 않게 몸통 아래쪽만 본다
		boolean[][] hands = new boolean[h][w];
		boolean[][] seen = new boolean[h][w];
		for (int startY = from; startY < h * HAND_TOP_ABOVE; startY++) {
			for (int startX = 0; startX < w; startX++) {
				if (seen[startY][startX] || !skin(img.getRGB(startX, startY))) {
					continue;
				}
				List<int[]> blob = new ArrayList<>(); // 이어진 피부색 덩어리 하나
				blob.add(new int[] { startX, startY });
				seen[startY][startX] = true;
				int bottom = startY;
				int left = startX;
				int right = startX;
				for (int i = 0; i < blob.size(); i++) {
					int[] p = blob.get(i);
					left = Math.min(left, p[0]);
					right = Math.max(right, p[0]);
					bottom = Math.max(bottom, p[1]);
					for (int[] d : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
						int x = p[0] + d[0];
						int y = p[1] + d[1];
						if (x >= 0 && x < w && y >= from && y < h && !seen[y][x] && skin(img.getRGB(x, y))) {
							seen[y][x] = true;
							blob.add(new int[] { x, y });
						}
					}
				}
				if (bottom < h * HAND_BOTTOM_ABOVE && right - left < h * HAND_MAX_WIDTH
						&& (near == null || blob.stream().filter(p -> near[p[1]][p[0]]).count() * 2 >= blob.size())) {
					blob.forEach(p -> hands[p[1]][p[0]] = true);
				}
			}
		}
		return hands;
	}

	private static boolean[][] grow(boolean[][] mask, int radius) {
		int h = mask.length;
		int w = mask[0].length;
		boolean[][] out = new boolean[h][w];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (!mask[y][x]) {
					continue;
				}
				for (int j = Math.max(0, y - radius); j <= Math.min(h - 1, y + radius); j++) {
					for (int i = Math.max(0, x - radius); i <= Math.min(w - 1, x + radius); i++) {
						out[j][i] = true;
					}
				}
			}
		}
		return out;
	}

	private static int outline(int height) {
		return (int) Math.max(1, Math.round(height * OUTLINE));
	}

	private static boolean dark(int argb) {
		return (argb >>> 24) > 0 && Math.max((argb >> 16) & 0xFF, Math.max((argb >> 8) & 0xFF, argb & 0xFF)) < 110;
	}

	/** 피부색(그늘진 손가락까지): 빨강 > 초록 >= 파랑 쪽이고 너무 어둡거나 진하지 않은 색 (노랑·주황 옷은 파랑이 적어 빠진다) */
	private static boolean skin(int argb) {
		int r = (argb >> 16) & 0xFF;
		int g = (argb >> 8) & 0xFF;
		int b = argb & 0xFF;
		return (argb >>> 24) > 128 && r >= 150 && r - g >= 18 && g >= b - 5 && b * 2 > r;
	}

	private static int colorDistance(int a, int b) {
		return Math.abs((a >>> 24) - (b >>> 24)) + Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF))
				+ Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF)) + Math.abs((a & 0xFF) - (b & 0xFF));
	}

	/** 투명도를 곱한 색 (투명한 곳은 0 — 투명 픽셀의 색이 비교에 끼지 않게) */
	private static int[][] premultiplied(BufferedImage img) {
		int[][] out = new int[img.getHeight()][img.getWidth()];
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int argb = img.getRGB(x, y);
				int a = argb >>> 24;
				out[y][x] = a << 24 | ((argb >> 16) & 0xFF) * a / 255 << 16 | ((argb >> 8) & 0xFF) * a / 255 << 8 | (argb & 0xFF) * a / 255;
			}
		}
		return out;
	}
}
