package com.wedding.guestbook.generation;

import static com.wedding.guestbook.generation.ImagePostProcessor.CHARACTER_SIZE;
import static com.wedding.guestbook.generation.ImagePostProcessor.SPRITE_COLUMNS;
import static com.wedding.guestbook.generation.ImagePostProcessor.SPRITE_ROWS;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * 다 만든 걷기 시트를 정지 그림(후보)과 비교해 눈에 띄게 다른 점을 찾는다. 고치지는 않고 관리자에게 알리기만 한다.
 *
 * <p>기준은 운영 하객 11명과 실제로 문제가 있던 시트로 쟀다 (2026-12-11):
 * <ul>
 * <li>머리 폭: 정상은 첫 칸과 3% 안, 얼굴이 커졌다 작아졌다 한 시트는 8% → 5%
 * <li>사라진 옷 색: 정상은 1% 이하, 보라 앞치마가 지워진 시트는 30% → 10%
 * <li>몸 안 구멍: 정상은 정지 그림보다 40px 안쪽(팔과 몸 사이 틈 등), 앞치마 시트는 139~358px → 100px
 * <li>다리 모양: 기준 그림(walk-legs.png)과 겹치는 정도. 정상 17명은 77~94%, 한쪽 다리만 뒤로 들어 절뚝이던 시트는 49% → 60%.
 *     기준 그림은 정상 하객 17명의 다리 윤곽을 포즈마다 평균 낸 것이다 (포즈 1~5, 칸의 맨 아래 42px).
 *     한복처럼 바닥까지 오는 치마는 멀쩡해도 걸릴 수 있다
 * </ul>
 * 손에 든 물건 하나가 빠지는 정도(실제로 있었다)는 옷 색 차이가 1% 라 못 잡는다.
 */
final class SheetCheck {

	private static final double MAX_HEAD_DIFFERENCE = 0.05;
	private static final double MAX_LOST_COLOR = 0.10;
	private static final int MAX_EXTRA_HOLES = 100;
	private static final double MIN_LEG_OVERLAP = 0.60;

	/** 머리 폭을 재는 부분: 키의 위 20% (옆으로 퍼진 머리카락이 시작되기 전) */
	private static final double HEAD_PART = 0.20;
	/** 옷을 보는 부분: 키의 42% ~ 76% (목 아래 ~ 무릎 위) */
	private static final double CLOTHES_FROM = 0.42;
	private static final double CLOTHES_TO = 0.76;
	/** 이만큼(RGB 거리) 안이면 같은 색. 명암과 화질 얼룩을 넘기려고 넉넉하게 */
	private static final int SAME_COLOR = 45;
	/** 정지 그림에서 차지하던 양의 이 비율 아래로 줄면 사라진 색 */
	private static final double VANISHED = 0.25;

	private static final BufferedImage LEGS = legs();

	private SheetCheck() {
	}

	private static BufferedImage legs() {
		try (InputStream in = SheetCheck.class.getResourceAsStream("/generation/walk-legs.png")) {
			return ImageIO.read(in);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static List<SheetIssue> check(BufferedImage sheet, BufferedImage candidate) {
		EnumSet<SheetIssue> issues = EnumSet.noneOf(SheetIssue.class);
		List<int[]> clothes = clothes(candidate);
		int allowedHoles = holes(candidate) + MAX_EXTRA_HOLES;
		double stillHead = 0;
		for (int i = 0; i < SPRITE_COLUMNS * SPRITE_ROWS; i++) {
			BufferedImage cell = sheet.getSubimage(i % SPRITE_COLUMNS * CHARACTER_SIZE, i / SPRITE_COLUMNS * CHARACTER_SIZE,
					CHARACTER_SIZE, CHARACTER_SIZE);
			double head = headWidth(cell);
			if (i == 0) {
				stillHead = head; // 첫 칸 = 정지
			}
			if (Math.abs(head / stillHead - 1) > MAX_HEAD_DIFFERENCE) {
				issues.add(SheetIssue.FACE_SIZE);
			}
			if (lostColor(clothes, clothes(cell)) > MAX_LOST_COLOR) {
				issues.add(SheetIssue.CLOTHES_COLOR);
			}
			if (holes(cell) > allowedHoles) {
				issues.add(SheetIssue.HOLES);
			}
		}
		if (legOverlap(sheet) < MIN_LEG_OVERLAP) {
			issues.add(SheetIssue.LEG_POSE);
		}
		return List.copyOf(issues);
	}

	/** 걷는 칸마다 다리가 기준 그림과 겹치는 비율(겹친 넓이 / 합친 넓이)의 평균 */
	private static double legOverlap(BufferedImage sheet) {
		double sum = 0;
		int cells = 0;
		for (int i = 0; i < ImagePostProcessor.WALK_LAYOUT.length; i++) {
			int pose = ImagePostProcessor.WALK_LAYOUT[i];
			if (pose == 0) {
				continue; // 정지
			}
			int cellX = i % SPRITE_COLUMNS * CHARACTER_SIZE;
			int top = (i / SPRITE_COLUMNS + 1) * CHARACTER_SIZE - LEGS.getHeight();
			int both = 0;
			int either = 0;
			for (int y = 0; y < LEGS.getHeight(); y++) {
				for (int x = 0; x < CHARACTER_SIZE; x++) {
					boolean drawn = sheet.getRGB(cellX + x, top + y) >>> 24 > 128;
					boolean expected = (LEGS.getRGB((pose - 1) * CHARACTER_SIZE + x, y) & 0xFF) > 128;
					both += drawn && expected ? 1 : 0;
					either += drawn || expected ? 1 : 0;
				}
			}
			sum += (double) both / either;
			cells++;
		}
		return sum / cells;
	}

	private static double headWidth(BufferedImage img) {
		BufferedImage body = ImagePostProcessor.cropToContent(img);
		return WalkSheetAssembler.span(body, (int) (body.getHeight() * HEAD_PART))[2];
	}

	private static List<int[]> clothes(BufferedImage img) {
		BufferedImage body = ImagePostProcessor.cropToContent(img);
		List<int[]> colors = new ArrayList<>();
		for (int y = (int) (body.getHeight() * CLOTHES_FROM); y < (int) (body.getHeight() * CLOTHES_TO); y++) {
			for (int x = 0; x < body.getWidth(); x++) {
				int argb = body.getRGB(x, y);
				int[] c = { (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF };
				if ((argb >>> 24) > 128 && Math.max(c[0], Math.max(c[1], c[2])) >= 50) { // 검은 외곽선은 뺀다
					colors.add(c);
				}
			}
		}
		return colors;
	}

	/** 정지 그림의 옷 색 중 이 칸에서 사라진 비율 (0 ~ 1) */
	private static double lostColor(List<int[]> still, List<int[]> cell) {
		int total = 0;
		int lost = 0;
		for (int i = 0; i < still.size(); i += 7) { // 몇 점만 뽑아 봐도 충분하다
			total++;
			if (share(still.get(i), cell) < share(still.get(i), still) * VANISHED) {
				lost++;
			}
		}
		return total == 0 ? 0 : (double) lost / total;
	}

	private static double share(int[] color, List<int[]> colors) {
		int total = 0;
		int same = 0;
		for (int i = 0; i < colors.size(); i += 5) {
			int[] c = colors.get(i);
			int dr = c[0] - color[0];
			int dg = c[1] - color[1];
			int db = c[2] - color[2];
			total++;
			same += dr * dr + dg * dg + db * db < SAME_COLOR * SAME_COLOR ? 1 : 0;
		}
		return total == 0 ? 0 : (double) same / total;
	}

	/** 바깥과 이어지지 않은 투명 픽셀 수 */
	private static int holes(BufferedImage img) {
		int w = img.getWidth() + 2; // 둘레에 한 칸 빈 테두리를 둔다
		int h = img.getHeight() + 2;
		boolean[] empty = new boolean[w * h];
		int count = 0;
		for (int i = 0; i < w * h; i++) {
			int x = i % w - 1;
			int y = i / w - 1;
			empty[i] = x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight() || (img.getRGB(x, y) >>> 24) < 128;
			count += empty[i] ? 1 : 0;
		}
		Deque<Integer> queue = new ArrayDeque<>(List.of(0));
		empty[0] = false;
		while (!queue.isEmpty()) {
			int p = queue.poll();
			count--;
			for (int n : new int[] { p % w > 0 ? p - 1 : -1, p % w < w - 1 ? p + 1 : -1, p - w, p + w }) {
				if (n >= 0 && n < w * h && empty[n]) {
					empty[n] = false;
					queue.add(n);
				}
			}
		}
		return count;
	}
}
