package com.wedding.guestbook.generation;

import static com.wedding.guestbook.generation.ImagePostProcessor.CHARACTER_SIZE;
import static com.wedding.guestbook.generation.ImagePostProcessor.SPRITE_COLUMNS;
import static com.wedding.guestbook.generation.ImagePostProcessor.SPRITE_ROWS;
import static com.wedding.guestbook.generation.ImagePostProcessor.WALK_LAYOUT;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 가 그린 6포즈 한 장(3열 x 2행) → 하객 화면용 12칸 걷기 시트(4열 x 3행, 칸마다 192px, 오른쪽 보기).
 *
 * <p>AI 는 같은 그림 안에서도 칸마다 크기, 다리 길이, 방향을 조금씩 다르게 그린다. 그대로 재생하면 커졌다 작아졌다 하고
 * 어떤 칸은 뒷걸음질한다. 그래서:
 * <ol>
 * <li>칸 나누기: 균등하게 자르지 않고 캐릭터 사이의 빈 배경을 찾아 나눈다 (AI 는 칸 간격을 고르게 그리지 않는다).
 * <li>크기: 첫 칸(정지)을 후보와 같은 키로 맞추고, 나머지는 머리 폭을 첫 칸과 같게 한 뒤 목 아래만 세로로 늘려 키를 맞춘다.
 *     머리만 맞추면 키가, 키만 맞추면 머리가 칸마다 달랐다.
 * <li>방향: 칸마다 머리 부분을 "오른쪽 보는 후보(=후보 좌우 반전)" 와 "왼쪽 보는 후보" 에 비교해 가까운 쪽으로 정하고,
 *     왼쪽이면 뒤집는다. AI 가 6칸을 통째로 반전해 그린 적도, 반전하지 않은 적도 있어서 매번 재야 한다.
 * <li>상체 고정: 걷는 칸의 얼굴·상체는 정지 칸 그림으로 바꾸고 다리만 쓴다 (UpperBodyLock).
 * <li>배치: WALK_LAYOUT 순서로 12칸에 놓는다. 머리 가운데를 칸 가운데에, 발을 칸 바닥에.
 * </ol>
 */
final class WalkSheetAssembler {

	static final int POSE_COLUMNS = 3;
	static final int POSE_ROWS = 2;
	/** 목 위치(키의 비율). 이 아래만 늘려 키를 맞춘다 — 머리·얼굴은 비율을 유지해야 다른 사람처럼 안 보인다 */
	private static final double NECK = 0.42;
	/** 칸끼리 머리 크기를 맞출 때 재는 부분: 키의 위 22%. 옆으로 퍼진 머리카락은 대개 그 아래에서 시작한다 */
	private static final double HEAD_PART = 0.22;
	/** 방향을 비교할 때 보는 부분: 키의 위쪽 절반(머리와 어깨). 다리는 포즈마다 달라서 뺀다 */
	private static final double DIRECTION_PART = 0.5;
	private static final int SIGNATURE_SIZE = 32;

	private WalkSheetAssembler() {
	}

	/**
	 * @param poses     배경을 지운 6포즈 그림
	 * @param candidate 고른 후보 (ImagePostProcessor.candidate 결과: 정사각 캔버스 바닥에 왼쪽 보기)
	 */
	static BufferedImage assemble(BufferedImage poses, BufferedImage candidate) {
		List<BufferedImage> cells = split(poses);
		BufferedImage body = ImagePostProcessor.cropToContent(candidate);
		// 후보가 캔버스에서 차지하는 비율 그대로 192px 칸에 (가짜 생성기의 64px 후보도 같은 비율로 커진다)
		int height = (int) Math.round(body.getHeight() * (double) CHARACTER_SIZE / candidate.getHeight());

		// 머리 폭은 후보 기준: 후보는 머리 크기를 신랑 비율로 맞췄는데(HeadNormalizer) 걷기 그림은 맞추기 전의 AI 원본을 보고 그려서,
		// 첫 칸(정지)의 머리를 기준으로 하면 서 있을 때와 걸을 때 머리 크기가 달랐다. 첫 칸도 다른 칸처럼 맞춘다
		int headWidth = (int) Math.round(span(body, (int) Math.round(body.getHeight() * HEAD_PART))[2] * (double) height / body.getHeight());
		List<BufferedImage> frames = new ArrayList<>();
		for (BufferedImage cell : cells) {
			frames.add(fit(cell, headWidth, height));
		}

		double[] facingLeft = signature(body);
		double[] facingRight = signature(mirror(body));
		for (int i = 0; i < frames.size(); i++) {
			// 얼굴 방향을 직접 잰다. 예전에는 "후보는 왼쪽을 본다" 고 믿고 후보와 비교만 해서, 후보가 오른쪽을 보면 시트 전체가 거꾸로 뒤집혔다.
			// 얼굴을 못 찾거나 정면이면 예전처럼 후보와 비교한다
			FaceDirection.Side side = FaceDirection.of(frames.get(i));
			double[] s = signature(frames.get(i));
			boolean left = side == FaceDirection.Side.UNKNOWN ? distance(s, facingLeft) < distance(s, facingRight)
					: side == FaceDirection.Side.LEFT;
			if (left) {
				frames.set(i, mirror(frames.get(i)));
				cells.set(i, mirror(cells.get(i)));
			}
		}

		// 걷는 칸은 상체를 정지 칸 그림으로 고정하고 다리만 쓴다. 이을 수 없으면(옷이 다르게 그려짐) 크기만 맞춘 칸을 그대로 쓴다
		List<BufferedImage> placed = new ArrayList<>();
		BufferedImage still = place(frames.get(0), height);
		placed.add(still);
		for (int i = 1; i < frames.size(); i++) {
			BufferedImage locked = UpperBodyLock.apply(still, cells.get(i), (double) height / cells.get(0).getHeight());
			placed.add(locked != null ? locked : place(frames.get(i), height));
		}

		BufferedImage sheet = new BufferedImage(CHARACTER_SIZE * SPRITE_COLUMNS, CHARACTER_SIZE * SPRITE_ROWS,
				BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = sheet.createGraphics();
		for (int i = 0; i < WALK_LAYOUT.length; i++) {
			int cellX = (i % SPRITE_COLUMNS) * CHARACTER_SIZE;
			int cellY = (i / SPRITE_COLUMNS) * CHARACTER_SIZE;
			g.drawImage(placed.get(WALK_LAYOUT[i]), cellX, cellY + CHARACTER_SIZE - height, null);
		}
		g.dispose();
		return sheet;
	}

	/** 칸 폭의 그림에 머리 가운데를 맞춰 놓는다. 다리를 넓게 벌려 칸을 넘는 부분은 잘린다 (옆 칸으로 넘어가지 않게) */
	private static BufferedImage place(BufferedImage frame, int height) {
		BufferedImage out = new BufferedImage(CHARACTER_SIZE, height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		int[] head = span(frame, (int) Math.round(height * HEAD_PART));
		g.drawImage(frame, CHARACTER_SIZE / 2 - head[3], 0, null);
		g.dispose();
		return out;
	}

	/** 머리 폭을 headWidth 로 맞춘 뒤(전체 배율), 목 아래만 세로로 늘리거나 줄여 키를 height 로 */
	private static BufferedImage fit(BufferedImage cell, int headWidth, int height) {
		// 머리를 재는 높이(완성된 키의 HEAD_PART)를 원래 크기로 되돌리려면 배율이 필요하고, 배율은 머리 폭으로 정한다 → 몇 번 되풀이해 맞춘다.
		// 칸마다 "제 키의 30%" 를 재던 예전 방식은 AI 가 그린 키가 칸마다 달라 재는 높이가 어긋났고,
		// 옆으로 퍼진 곱슬머리가 어떤 칸에서만 걸려 머리가 커졌다 작아졌다 했다 (2026-12-11 운영)
		double k = (double) height / cell.getHeight();
		for (int i = 0; i < 8; i++) {
			k = (double) headWidth / span(cell, (int) Math.round(height * HEAD_PART / k))[2];
		}
		BufferedImage scaled = ImagePostProcessor.resize(cell,
				Math.max(1, (int) Math.round(cell.getWidth() * k)), Math.max(1, (int) Math.round(cell.getHeight() * k)));
		int neck = Math.min((int) (scaled.getHeight() * NECK), height - 1);
		BufferedImage lower = ImagePostProcessor.resize(scaled.getSubimage(0, neck, scaled.getWidth(), scaled.getHeight() - neck),
				scaled.getWidth(), height - neck);

		BufferedImage out = new BufferedImage(scaled.getWidth(), height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(scaled.getSubimage(0, 0, scaled.getWidth(), neck), 0, 0, null);
		g.drawImage(lower, 0, neck, null);
		g.dispose();
		return out;
	}

	/** 캐릭터 사이의 빈 배경을 찾아 POSE_ROWS x POSE_COLUMNS 칸으로 나누고, 칸마다 캐릭터만 잘라 낸다 (왼쪽 위부터) */
	static List<BufferedImage> split(BufferedImage img) {
		List<BufferedImage> cells = new ArrayList<>();
		boolean[] rowFilled = new boolean[img.getHeight()];
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth() && !rowFilled[y]; x++) {
				rowFilled[y] = opaque(img.getRGB(x, y));
			}
		}
		for (int[] rows : bands(rowFilled, POSE_ROWS)) {
			boolean[] columnFilled = new boolean[img.getWidth()];
			for (int x = 0; x < img.getWidth(); x++) {
				for (int y = rows[0]; y < rows[1] && !columnFilled[x]; y++) {
					columnFilled[x] = opaque(img.getRGB(x, y));
				}
			}
			for (int[] columns : bands(columnFilled, POSE_COLUMNS)) {
				BufferedImage part = img.getSubimage(columns[0], rows[0], columns[1] - columns[0], rows[1] - rows[0]);
				cells.add(copy(ImagePostProcessor.cropToContent(part)));
			}
		}
		return cells;
	}

	/**
	 * 채워진 구간 중 가장 긴 count 개를 캐릭터로 보고, 그 사이 빈칸의 가운데에서 자른다.
	 * 머리카락 끝 같은 작은 조각이 따로 떨어져 있어도 긴 구간만 세므로 칸 수가 틀어지지 않는다.
	 * 구간이 count 개보다 적으면(캐릭터끼리 붙음) 균등하게 자른다.
	 */
	private static List<int[]> bands(boolean[] filled, int count) {
		List<int[]> spans = new ArrayList<>();
		int start = -1;
		for (int i = 0; i <= filled.length; i++) {
			boolean on = i < filled.length && filled[i];
			if (on && start < 0) {
				start = i;
			}
			else if (!on && start >= 0) {
				spans.add(new int[] { start, i });
				start = -1;
			}
		}
		List<int[]> cuts = new ArrayList<>();
		if (spans.size() < count) {
			for (int i = 0; i < count; i++) {
				cuts.add(new int[] { filled.length * i / count, filled.length * (i + 1) / count });
			}
			return cuts;
		}
		List<int[]> longest = new ArrayList<>(spans);
		longest.sort((a, b) -> (b[1] - b[0]) - (a[1] - a[0]));
		longest = new ArrayList<>(longest.subList(0, count));
		longest.sort((a, b) -> a[0] - b[0]);
		int from = 0;
		for (int i = 0; i < count; i++) {
			int to = i == count - 1 ? filled.length : (longest.get(i)[1] + longest.get(i + 1)[0]) / 2;
			cuts.add(new int[] { from, to });
			from = to;
		}
		return cuts;
	}

	/**
	 * 머리(키의 위 30%)의 {왼쪽, 오른쪽, 폭, 가운데}.
	 * 몸통·팔·다리는 포즈마다 폭이 달라지지만 머리는 그대로라 크기와 위치를 맞추는 기준으로 쓴다.
	 */
	static int[] headSpan(BufferedImage img) {
		int top = -1;
		int bottom = -1;
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				if (opaque(img.getRGB(x, y))) {
					if (top < 0) {
						top = y;
					}
					bottom = y;
					break;
				}
			}
		}
		if (top < 0) {
			throw new IllegalStateException("칸에 캐릭터가 없습니다");
		}
		return span(img, (int) ((bottom - top + 1) * 0.3));
	}

	/** 캐릭터 맨 위에서 rows 줄 안의 {왼쪽, 오른쪽, 폭, 가운데} */
	static int[] span(BufferedImage img, int rows) {
		int top = 0;
		while (top < img.getHeight() && emptyRow(img, top)) {
			top++;
		}
		if (top == img.getHeight()) {
			throw new IllegalStateException("칸에 캐릭터가 없습니다");
		}
		int headBottom = Math.min(img.getHeight(), top + rows);
		int left = Integer.MAX_VALUE;
		int right = -1;
		for (int y = top; y < Math.max(headBottom, top + 1); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				if (opaque(img.getRGB(x, y))) {
					left = Math.min(left, x);
					right = Math.max(right, x);
				}
			}
		}
		return new int[] { left, right, right - left + 1, (left + right + 1) / 2 };
	}

	private static boolean emptyRow(BufferedImage img, int y) {
		for (int x = 0; x < img.getWidth(); x++) {
			if (opaque(img.getRGB(x, y))) {
				return false;
			}
		}
		return true;
	}

	/** 머리와 어깨 부분을 32x32 로 줄인 색 (투명도를 곱해서: 투명한 곳은 0) */
	private static double[] signature(BufferedImage img) {
		BufferedImage body = ImagePostProcessor.cropToContent(img);
		int part = Math.max(1, (int) (body.getHeight() * DIRECTION_PART));
		BufferedImage small = ImagePostProcessor.resizeSmooth(body.getSubimage(0, 0, body.getWidth(), part),
				SIGNATURE_SIZE, SIGNATURE_SIZE);
		double[] values = new double[SIGNATURE_SIZE * SIGNATURE_SIZE * 3];
		int i = 0;
		for (int y = 0; y < SIGNATURE_SIZE; y++) {
			for (int x = 0; x < SIGNATURE_SIZE; x++) {
				int argb = small.getRGB(x, y);
				double a = ((argb >>> 24) & 0xFF) / 255.0;
				values[i++] = ((argb >> 16) & 0xFF) * a;
				values[i++] = ((argb >> 8) & 0xFF) * a;
				values[i++] = (argb & 0xFF) * a;
			}
		}
		return values;
	}

	private static double distance(double[] a, double[] b) {
		double sum = 0;
		for (int i = 0; i < a.length; i++) {
			sum += Math.abs(a[i] - b[i]);
		}
		return sum;
	}

	static BufferedImage mirror(BufferedImage img) {
		BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				out.setRGB(img.getWidth() - 1 - x, y, img.getRGB(x, y));
			}
		}
		return out;
	}

	/** getSubimage 는 원본과 픽셀을 같이 쓴다 → 뒤에서 원본을 고쳐도 영향 없게 복사 */
	private static BufferedImage copy(BufferedImage img) {
		BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(img, 0, 0, null);
		g.dispose();
		return out;
	}

	private static boolean opaque(int argb) {
		return (argb >>> 24) >= 16;
	}
}
