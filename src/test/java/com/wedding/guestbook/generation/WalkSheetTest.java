package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/**
 * AI 가 그린 6포즈 한 장(3열 x 2행) → 하객 화면용 12칸 걷기 시트(4열 x 3행).
 * AI 는 칸마다 크기, 다리 길이, 방향을 제멋대로 그린다. 그걸 일부러 섞은 가짜 그림으로 확인한다.
 */
class WalkSheetTest {

	private static final int CELL = ImagePostProcessor.CHARACTER_SIZE;
	private static final Color MAGENTA = new Color(0xFF00FF);
	private static final Color HAIR = new Color(0x202020);
	private static final Color SKIN = new Color(0xF2C8A8);
	/** 포즈마다 옷 색을 다르게 해서 결과 칸이 어느 포즈인지 알아본다 */
	private static final Color[] POSE_COLORS = { new Color(0xD03030), new Color(0x30A030), new Color(0x3050D0),
			new Color(0xE0C020), new Color(0x20B0B0), new Color(0xE07010) };

	private final ImagePostProcessor processor = new ImagePostProcessor();

	/** 후보(왼쪽 보기, 192px 캔버스 바닥에 키 168px) */
	private static byte[] candidate() throws IOException {
		BufferedImage img = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		person(g, CELL / 2, CELL, 3, POSE_COLORS[0], true, 16, 4);
		g.dispose();
		return png(img);
	}

	/**
	 * AI 6포즈 흉내: 960x640 마젠타 바탕, 320px 칸마다 한 명.
	 * 크기(unit)가 칸마다 다르고, 4번 칸은 다리가 길고, 뒤쪽 세 칸은 반대(오른쪽)를 본다.
	 */
	private static BufferedImage poses() {
		double[] units = { 4, 4, 5, 4, 3.5, 4.5 };
		int[] legs = { 16, 16, 16, 22, 16, 16 };
		BufferedImage img = new BufferedImage(960, 640, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 960, 640);
		for (int i = 0; i < 6; i++) {
			int cx = (i % 3) * 320 + 160;
			int bottom = (i / 3) * 320 + 300;
			person(g, cx, bottom, units[i], POSE_COLORS[i], i < 3, legs[i], 2 + i);
		}
		g.dispose();
		return img;
	}

	/**
	 * 머리(머리카락 + 한쪽으로 치우친 얼굴) / 옷 / 다리 두 개. faceLeft 면 얼굴이 머리 왼쪽에 있다 (= 왼쪽을 본다).
	 * 키 = (22 + 18 + legLength) * unit
	 */
	private static void person(Graphics2D g, int cx, int bottom, double u, Color body, boolean faceLeft, int legLength,
			int spread) {
		int top = bottom - (int) Math.round((40 + legLength) * u);
		int headW = (int) Math.round(26 * u);
		g.setColor(HAIR);
		g.fillRect(cx - headW / 2, top, headW, (int) Math.round(22 * u));
		g.setColor(SKIN);
		int faceW = (int) Math.round(14 * u);
		int faceX = faceLeft ? cx - headW / 2 + (int) Math.round(2 * u) : cx + headW / 2 - (int) Math.round(2 * u) - faceW;
		g.fillRect(faceX, top + (int) Math.round(8 * u), faceW, (int) Math.round(12 * u));
		g.setColor(body);
		int bodyW = (int) Math.round(20 * u);
		g.fillRect(cx - bodyW / 2, top + (int) Math.round(22 * u), bodyW, (int) Math.round(18 * u));
		g.setColor(HAIR);
		int legW = (int) Math.round(6 * u);
		int legTop = top + (int) Math.round(40 * u);
		g.fillRect(cx - (int) Math.round(spread * u) - legW, legTop, legW, bottom - legTop);
		g.fillRect(cx + (int) Math.round(spread * u), legTop, legW, bottom - legTop);
	}

	@Test
	void 여섯_포즈를_배치표대로_12칸_시트로_만든다() throws IOException {
		BufferedImage sheet = read(processor.spriteSheet(png(poses()), candidate()));

		assertThat(sheet.getWidth()).isEqualTo(CELL * ImagePostProcessor.SPRITE_COLUMNS);
		assertThat(sheet.getHeight()).isEqualTo(CELL * ImagePostProcessor.SPRITE_ROWS);
		for (int i = 0; i < 12; i++) {
			BufferedImage cell = cell(sheet, i);
			int[] box = box(cell);
			int y = box[1] + (int) ((box[3] - box[1]) * 0.48); // 목 바로 아래 = 옷
			Color expected = POSE_COLORS[ImagePostProcessor.WALK_LAYOUT[i]];
			assertThat(near(new Color(cell.getRGB(headCenter(cell), y), true), expected))
					.as("%d번 칸은 %d번 포즈", i, ImagePostProcessor.WALK_LAYOUT[i]).isTrue();
		}
	}

	@Test
	void 모든_칸이_후보와_같은_키_같은_머리_폭_같은_바닥() throws IOException {
		BufferedImage sheet = read(processor.spriteSheet(png(poses()), candidate()));

		int[] first = box(cell(sheet, 0));
		int firstHead = headWidth(cell(sheet, 0));
		assertThat(first[3] - first[1]).as("후보 키 168px").isBetween(167, 169);
		for (int i = 0; i < 12; i++) {
			BufferedImage cell = cell(sheet, i);
			int[] box = box(cell);
			assertThat(box[3] - box[1]).as("%d번 칸 키", i).isBetween(167, 169);
			assertThat(headWidth(cell)).as("%d번 칸 머리 폭", i).isBetween(firstHead - 2, firstHead + 2);
			assertThat(box[3]).as("%d번 칸 발이 바닥", i).isEqualTo(CELL);
		}
	}

	@Test
	void 칸마다_방향이_달라도_모두_오른쪽을_보게_맞춘다() throws IOException {
		// 하객 화면은 시트가 오른쪽을 본다고 보고, 왼쪽으로 걸을 때만 뒤집는다
		BufferedImage sheet = read(processor.spriteSheet(png(poses()), candidate()));

		for (int i = 0; i < 12; i++) {
			BufferedImage cell = cell(sheet, i);
			assertThat(faceCenter(cell)).as("%d번 칸 얼굴이 머리 오른쪽", i).isGreaterThan(headCenter(cell));
		}
	}

	@Test
	void 캐릭터_안의_작은_마젠타_틈도_지운다() throws IOException {
		// 배경과 거리가 멀어 갇힌 배경 지우기(60)에는 안 걸리지만 누가 봐도 보라색인 작은 점 (머리카락 사이에 남았었다)
		BufferedImage poses = poses();
		for (int y = 100; y < 104; y++) {
			for (int x = 150; x < 154; x++) {
				poses.setRGB(x, y, new Color(200, 60, 190).getRGB());
			}
		}

		BufferedImage sheet = read(processor.spriteSheet(png(poses), candidate()));

		for (int y = 0; y < sheet.getHeight(); y++) {
			for (int x = 0; x < sheet.getWidth(); x++) {
				int argb = sheet.getRGB(x, y);
				int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
				boolean purple = (argb >>> 24) >= 128 && Math.abs(r - b) < 60 && Math.min(r, b) - g > 60;
				assertThat(purple).as("(%d,%d) 보라 점", x, y).isFalse();
			}
		}
	}

	@Test
	void 머리_비율로_길쭉하거나_머리가_너무_큰_후보를_알아본다() throws IOException {
		BufferedImage chibi = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = chibi.createGraphics();
		person(g, CELL / 2, CELL, 3, POSE_COLORS[0], true, 20, 4); // 머리 폭 78 / 키 180 = 0.43
		g.dispose();
		BufferedImage tall = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		g = tall.createGraphics();
		person(g, CELL / 2, CELL, 2, POSE_COLORS[0], true, 50, 4); // 머리 폭 52 / 키 180 = 0.29
		g.dispose();

		BufferedImage bigHead = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		g = bigHead.createGraphics();
		person(g, CELL / 2, CELL, 3.5, POSE_COLORS[0], true, 6, 2); // 머리 폭 91 / 키 161 = 0.57
		g.dispose();

		// 기준은 새 신랑 그림(머리 폭 / 키 = 0.42). 예전 기준(0.48)으로 괜찮던 0.48 도 이제는 머리가 크다.
		// 전신 셀카처럼 길쭉한 0.39 는 여전히 틀린 그림이다
		assertThat(ImagePostProcessor.headRatioOk(processor.headRatio(png(chibi)))).isTrue();
		assertThat(ImagePostProcessor.headRatioOk(processor.headRatio(png(tall)))).isFalse();
		assertThat(ImagePostProcessor.headRatioOk(processor.headRatio(png(bigHead)))).isFalse();
		assertThat(ImagePostProcessor.headRatioOk(0.39)).isFalse();
		assertThat(ImagePostProcessor.headRatioOk(0.40)).isTrue();
		assertThat(ImagePostProcessor.headRatioOk(0.42)).isTrue();
		assertThat(ImagePostProcessor.headRatioOk(0.46)).isTrue();
		assertThat(ImagePostProcessor.headRatioOk(0.48)).isFalse();
		assertThat(ImagePostProcessor.TARGET_HEAD_RATIO).isEqualTo(0.42);
	}

	/** AI 그림 흉내: 640px 마젠타 바탕에 한 명 (머리 폭 26u / 키 (40 + legLength)u) */
	private static byte[] aiCharacter(int legLength) throws IOException {
		BufferedImage img = new BufferedImage(640, 640, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 640, 640);
		person(g, 320, 600, 8, POSE_COLORS[0], true, legLength, 4);
		g.dispose();
		return png(img);
	}

	@Test
	void 후보의_머리_크기를_신랑_비율로_맞춘다() throws IOException {
		// AI 는 프롬프트로 비율을 줘도 0.40 ~ 0.44 로 제각각 그렸다 (2026-12-08). 범위 안이면 머리만 늘리거나 줄여 0.42 로
		for (int leg : new int[] { 25, 18 }) { // 26/65 = 0.40, 26/58 = 0.45
			double ratio = processor.headRatio(processor.candidate(aiCharacter(leg)));
			assertThat(ratio).as("다리 %d", leg).isCloseTo(ImagePostProcessor.TARGET_HEAD_RATIO, org.assertj.core.data.Offset.offset(0.01));
		}
	}

	@Test
	void 비율이_크게_틀린_후보는_고치지_않고_다시_만들게_둔다() throws IOException {
		// 0.29 처럼 크게 틀린 그림을 억지로 늘리면 일그러진다 → 그대로 두어 처리기가 한 장 더 만들게
		double ratio = processor.headRatio(processor.candidate(aiCharacter(50)));
		assertThat(ImagePostProcessor.headRatioOk(ratio)).isFalse();
	}

	@Test
	void 걷기_시트의_모든_칸은_후보와_같은_머리_비율이다() throws IOException {
		// 걷기 그림은 머리를 맞추기 전의 AI 원본을 보고 그려서 첫 칸(정지)의 머리가 후보와 달랐다 → 모든 칸을 후보의 머리 폭에 맞춘다
		byte[] candidate = processor.candidate(aiCharacter(25));
		double expected = processor.headRatio(candidate);
		BufferedImage sheet = read(processor.spriteSheet(png(poses()), candidate));
		for (int i = 0; i < 12; i++) {
			assertThat(processor.headRatio(png(cell(sheet, i)))).as("칸 %d", i)
					.isCloseTo(expected, org.assertj.core.data.Offset.offset(0.015));
		}
	}

	@Test
	void 얼굴이_어느_쪽을_보는지_알아본다() throws IOException {
		assertThat(processor.facesRight(candidate())).isFalse();
		assertThat(processor.facesRight(processor.mirrored(candidate()))).isTrue();
	}

	@Test
	void 후보가_반대쪽을_보고_있어도_걷기_시트는_모두_오른쪽을_본다() throws IOException {
		// 예전에는 "후보는 왼쪽을 본다" 고 믿고 후보와 비교만 해서, 후보가 오른쪽을 보면 시트 전체가 거꾸로 뒤집혔다 (뒷걸음질)
		BufferedImage sheet = read(processor.spriteSheet(png(poses()), processor.mirrored(candidate())));

		for (int i = 0; i < 12; i++) {
			assertThat(processor.facesRight(png(cell(sheet, i)))).as("칸 %d", i).isTrue();
		}
	}

	/** 화질 얼룩이 낀 보라 앞치마: 점마다 조금씩 달라 "지울 보라" 기준선을 넘나든다 (실제 하객 옷 색 117,47,100) */
	private static void purpleApron(BufferedImage img, int x, int y, int w, int h) {
		java.util.Random random = new java.util.Random(7);
		for (int j = y; j < y + h; j++) {
			for (int i = x; i < x + w; i++) {
				int n = random.nextInt(25) - 8;
				img.setRGB(i, j, new Color(117 + n / 2, 42 - n / 4, 104 + n / 2).getRGB());
			}
		}
	}

	@Test
	void 보라색_옷은_마젠타_찌꺼기로_보고_지우지_않는다() throws IOException {
		// 실제 운영 (2026-12-11): 보라 앞치마가 걷는 칸에서만 구멍이 숭숭 뚫렸다
		BufferedImage still = read(candidate());
		BufferedImage candidate = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		candidate.createGraphics().drawImage(still, 0, 0, null);
		purpleApron(candidate, CELL / 2 - 24, CELL - 168 + 70, 48, 44);
		BufferedImage poses = poses();
		double[] units = { 4, 4, 5, 4, 3.5, 4.5 };
		int[] legs = { 16, 16, 16, 22, 16, 16 };
		for (int i = 0; i < 6; i++) {
			int top = (i / 3) * 320 + 300 - (int) Math.round((40 + legs[i]) * units[i]);
			purpleApron(poses, (i % 3) * 320 + 160 - (int) (8 * units[i]), top + (int) (23.5 * units[i]), (int) (16 * units[i]), (int) (15 * units[i]));
		}

		byte[] sheet = processor.spriteSheet(png(poses), png(candidate));

		for (int i = 0; i < 12; i++) {
			BufferedImage cell = cell(read(sheet), i);
			for (int y = CELL - 168 + 78; y < CELL - 168 + 106; y++) {
				for (int x = CELL / 2 - 16; x < CELL / 2 + 16; x++) {
					assertThat(cell.getRGB(x, y) >>> 24).as("칸 %d (%d,%d)", i, x, y).isEqualTo(255);
				}
			}
		}
	}

	@Test
	void 옆으로_퍼진_머리카락이_있어도_모든_칸의_머리_크기가_같다() throws IOException {
		// 실제 운영 (2026-12-11): 곱슬머리가 머리 폭을 재는 범위(키의 30%) 끝에 걸리는 칸과 안 걸리는 칸이 있어 얼굴이 커졌다 작아졌다 했다
		BufferedImage candidate = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = candidate.createGraphics();
		person(g, CELL / 2, CELL, 3, POSE_COLORS[0], true, 16, 4);
		curls(g, CELL / 2, CELL, 3, 16);
		g.dispose();
		BufferedImage poses = poses();
		double[] units = { 4, 4, 5, 4, 3.5, 4.5 };
		int[] legs = { 16, 16, 16, 22, 16, 16 };
		g = poses.createGraphics();
		for (int i = 0; i < 6; i++) {
			curls(g, (i % 3) * 320 + 160, (i / 3) * 320 + 300, units[i], legs[i]);
		}
		g.dispose();

		BufferedImage sheet = read(processor.spriteSheet(png(poses), png(candidate)));

		for (int i = 0; i < 12; i++) {
			assertThat(widthAt(cell(sheet, i), CELL - 168 + 20)).as("칸 %d 머리 폭", i).isBetween(76, 80); // 후보의 머리 폭 78
		}
	}

	/** 머리 양옆으로 퍼진 머리카락: 키(40 + legLength)의 약 31% 높이에서 시작 */
	private static void curls(Graphics2D g, int cx, int bottom, double u, int legLength) {
		int top = bottom - (int) Math.round((40 + legLength) * u);
		g.setColor(HAIR);
		g.fillRect(cx - (int) Math.round(18 * u), top + (int) Math.round(17.5 * u), (int) Math.round(36 * u), (int) Math.round(4 * u));
	}

	private static int widthAt(BufferedImage img, int y) {
		int n = 0;
		for (int x = 0; x < img.getWidth(); x++) {
			n += (img.getRGB(x, y) >>> 24) > 128 ? 1 : 0;
		}
		return n;
	}

	@Test
	void 정지_그림과_다른_걷기_시트를_알아본다() throws IOException {
		BufferedImage candidate = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = candidate.createGraphics();
		person(g, CELL / 2, CELL, 3, POSE_COLORS[0], true, 16, 4);
		g.dispose();
		assertThat(processor.checkSheet(png(sheetOf(3, POSE_COLORS[0], false)), png(candidate))).isEmpty();
		assertThat(processor.checkSheet(png(sheetOf(3, POSE_COLORS[1], false)), png(candidate))).containsExactly(SheetIssue.CLOTHES_COLOR);
		assertThat(processor.checkSheet(png(sheetOf(3.3, POSE_COLORS[0], false)), png(candidate))).contains(SheetIssue.FACE_SIZE);
		assertThat(processor.checkSheet(png(sheetOf(3, POSE_COLORS[0], true)), png(candidate))).contains(SheetIssue.HOLES);
	}

	/** 첫 칸은 후보와 같고, 4번 칸만 크기 unit·옷 색 body·구멍이 다른 시트 */
	private static BufferedImage sheetOf(double unit, Color body, boolean hole) throws IOException {
		BufferedImage sheet = new BufferedImage(CELL * 4, CELL * 3, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = sheet.createGraphics();
		for (int i = 0; i < 12; i++) {
			person(g, i % 4 * CELL + CELL / 2, (i / 4 + 1) * CELL, i == 4 ? unit : 3, i == 4 ? body : POSE_COLORS[0], false, 16, 4);
		}
		g.dispose();
		for (int i = 0; i < 12; i++) {
			legs(sheet, i, ImagePostProcessor.WALK_LAYOUT[i]);
		}
		if (hole) {
			for (int y = 0; y < 14; y++) {
				for (int x = 0; x < 14; x++) {
					sheet.setRGB(CELL / 2 - 7 + x, CELL * 2 - 85 + y, 0);
				}
			}
		}
		return sheet;
	}

	/** 칸의 다리(아래 42px)를 기준 다리 그림(walk-legs.png)의 pose 번 모양으로 바꾼다. 0(정지)이면 그대로 */
	private static void legs(BufferedImage sheet, int cell, int pose) throws IOException {
		if (pose == 0) {
			return;
		}
		BufferedImage ref = ImageIO.read(WalkSheetTest.class.getResource("/generation/walk-legs.png"));
		Graphics2D g = sheet.createGraphics(); // 골반: 막대 다리와 기준 다리 사이가 비면 구멍으로 보인다
		g.setColor(HAIR);
		g.fillRect(cell % 4 * CELL + CELL / 2 - 30, (cell / 4 + 1) * CELL - 48, 60, 6);
		g.dispose();
		for (int y = 0; y < ref.getHeight(); y++) {
			for (int x = 0; x < CELL; x++) {
				boolean leg = (ref.getRGB((pose - 1) * CELL + x, y) & 0xFF) > 128;
				sheet.setRGB(cell % 4 * CELL + x, (cell / 4 + 1) * CELL - ref.getHeight() + y, leg ? HAIR.getRGB() : 0);
			}
		}
	}

	@Test
	void 다리가_정한_포즈와_많이_다르면_알아본다() throws IOException {
		// 실제 운영 (2026-12-11): AI 가 포즈 그림을 따르지 않고 모든 칸에서 같은 다리만 뒤로 들어, 절뚝이며 걷는 하객이 있었다
		BufferedImage candidate = new BufferedImage(CELL, CELL, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = candidate.createGraphics();
		person(g, CELL / 2, CELL, 3, POSE_COLORS[0], true, 16, 4);
		g.dispose();
		BufferedImage sheet = sheetOf(3, POSE_COLORS[0], false);
		assertThat(processor.checkSheet(png(sheet), png(candidate))).doesNotContain(SheetIssue.LEG_POSE);

		for (int i = 1; i < 12; i++) { // 다리를 넓게 벌린 채 굳은 시트
			g = sheet.createGraphics();
			g.setComposite(java.awt.AlphaComposite.Clear);
			g.fillRect(i % 4 * CELL, (i / 4 + 1) * CELL - 42, CELL, 42);
			g.setComposite(java.awt.AlphaComposite.SrcOver);
			g.setColor(HAIR);
			g.fillRect(i % 4 * CELL + 50, (i / 4 + 1) * CELL - 42, 18, 42);
			g.fillRect(i % 4 * CELL + 118, (i / 4 + 1) * CELL - 42, 18, 42);
			g.dispose();
		}
		assertThat(processor.checkSheet(png(sheet), png(candidate))).containsExactly(SheetIssue.LEG_POSE);
	}

	/** 옷이 모두 같은 6포즈. 아랫줄은 머리만 8% 크고 몸은 같다 (AI 가 실제로 이렇게 그린다). 다리는 칸마다 벌린 폭이 다르다 */
	private static BufferedImage sameClothesPoses() {
		BufferedImage img = new BufferedImage(960, 640, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 960, 640);
		for (int i = 0; i < 6; i++) {
			int cx = (i % 3) * 320 + 160;
			int bottom = (i / 3) * 320 + 300;
			person(g, cx, bottom, 4, POSE_COLORS[0], true, 16, 2 + i);
			g.setColor(new Color(0x2050A0)); // 가슴 무늬
			g.fillRect(cx - 20, bottom - 120, 12, 24);
			if (i >= 3) {
				g.setColor(HAIR);
				g.fillRect(cx - 56, bottom - 224 - 4, 112, 60);
				g.setColor(SKIN);
				g.fillRect(cx - 48, bottom - 192, 56, 48);
			}
		}
		g.dispose();
		return img;
	}

	@Test
	void 걷는_칸의_얼굴과_상체는_정지_칸과_똑같고_다리만_다르다() throws IOException {
		// 칸마다 상체가 조금씩 달라 걸을 때 어수선했다 (2026-12-11 운영 하객 11명: 칸이 바뀔 때마다 상체 그림의 절반이 달라짐)
		BufferedImage sheet = read(processor.spriteSheet(png(sameClothesPoses()), candidate()));

		BufferedImage still = cell(sheet, 0);
		for (int i = 1; i < 12; i++) {
			BufferedImage cell = cell(sheet, i);
			for (int y = 0; y < CELL - 168 + 95; y++) { // 머리끝 ~ 허리 조금 위 (키 168 의 57%)
				for (int x = 0; x < CELL; x++) {
					assertThat(cell.getRGB(x, y)).as("칸 %d (%d,%d)", i, x, y).isEqualTo(still.getRGB(x, y));
				}
			}
		}
		// 다리는 포즈마다 다르다: 5번째 포즈(8번째 칸)는 정지보다 넓게 벌린다
		assertThat(widthSpan(cell(sheet, 7), CELL - 10)).isGreaterThan(widthSpan(still, CELL - 10) + 10);
	}

	@Test
	void 칸마다_손_높이가_달라도_걷는_칸의_손은_정지_칸과_같다() throws IOException {
		// 실제 AI 그림 (2026-12-11): 잇는 선이 손목을 지나가 팔은 정지 칸, 손은 걷는 칸 것이 되어 손이 오르내리고 팔 길이가 달라 보였다
		BufferedImage poses = sameClothesPoses();
		double[] handBottoms = { 42, 43, 43.5, 41, 40.5, 42 }; // 머리끝에서 손끝까지 (키 56)
		Graphics2D g = poses.createGraphics();
		g.setColor(SKIN);
		for (int i = 0; i < 6; i++) {
			int cx = (i % 3) * 320 + 160;
			int top = (i / 3) * 320 + 300 - 224;
			int armHeight = (int) Math.round((handBottoms[i] - 24) * 4);
			g.fillRect(cx - 56, top + 96, 16, armHeight);
			g.fillRect(cx + 40, top + 96, 16, armHeight);
		}
		g.dispose();

		BufferedImage sheet = read(processor.spriteSheet(png(poses), candidate()));

		for (int i = 1; i < 12; i++) {
			for (int y = CELL - 168 + 72; y < CELL; y++) { // 어깨 아래
				for (int x = 0; x < CELL; x++) {
					assertThat(skin(cell(sheet, i).getRGB(x, y))).as("칸 %d (%d,%d) 손", i, x, y)
							.isEqualTo(skin(cell(sheet, 0).getRGB(x, y)));
				}
			}
		}
	}

	@Test
	void 칸마다_윗옷_길이가_달라도_밑단은_정지_칸과_같다() throws IOException {
		// 실제 AI 그림 (2026-12-11): 아랫줄 칸의 티셔츠·점퍼를 짧게 그려서 걸을 때 밑단이 오르내렸다
		BufferedImage poses = sameClothesPoses();
		Graphics2D g = poses.createGraphics();
		g.setColor(HAIR); // 다리와 같은 색의 바지 허리: 윗옷이 그만큼 짧아진다
		for (int i = 0; i < 6; i++) {
			int bottom = (i / 3) * 320 + 300;
			int shorter = i < 3 ? 0 : 10;
			g.fillRect((i % 3) * 320 + 160 - 40, bottom - 64 - shorter, 80, 12 + shorter);
		}
		g.dispose();

		BufferedImage sheet = read(processor.spriteSheet(png(poses), candidate()));

		int still = hem(cell(sheet, 0));
		for (int i = 1; i < 12; i++) {
			assertThat(hem(cell(sheet, i))).as("칸 %d 밑단", i).isEqualTo(still);
		}
	}

	/** 가운데 열에서 윗옷(빨강)이 끝나는 줄 */
	private static int hem(BufferedImage cell) {
		int y = CELL - 1;
		while (!near(new Color(cell.getRGB(CELL / 2, y)), POSE_COLORS[0])) {
			y--;
		}
		return y;
	}

	@Test
	void 손을_고정해도_손과_바지_사이에_틈이_생기지_않는다() throws IOException {
		// 손 안쪽이 칸마다 1~2px 다르면, 포즈의 손을 지운 자리가 바지와 손 사이의 흰 줄로 남았다
		BufferedImage poses = sameClothesPoses();
		Graphics2D g = poses.createGraphics();
		for (int i = 0; i < 6; i++) {
			int cx = (i % 3) * 320 + 160;
			int bottom = (i / 3) * 320 + 300;
			int inside = i == 0 ? 0 : 4; // 걷는 칸은 바지가 좁고 손이 안쪽으로 들어와 있다
			g.setColor(new Color(i == 0 ? 0x7090B0 : 0x506080));
			g.fillRect(cx - 40 + inside, bottom - 64, 80 - 2 * inside, 30);
			g.setColor(SKIN);
			g.fillRect(cx - 56, bottom - 64, 16 + inside, 12);
			g.fillRect(cx + 40 - inside, bottom - 64, 16 + inside, 12);
		}
		g.dispose();

		BufferedImage sheet = read(processor.spriteSheet(png(poses), candidate()));

		for (int i = 0; i < 12; i++) {
			BufferedImage cell = cell(sheet, i);
			int y = CELL - 45; // 손 높이의 가운데
			assertThat(widthAt(cell, y)).as("칸 %d 는 빈틈없이 이어진다", i).isEqualTo(widthSpan(cell, y));
		}
	}

	@Test
	void 베이지색_바지를_손으로_보고_지우지_않는다() throws IOException {
		// 실제 운영 (2026-12-11, 성현정 님): 뒤쪽 허벅지만 외곽선으로 나뉘어 작은 피부색 조각이 되는 포즈에서, 허벅지를 손으로 보고 지워 세로 줄무늬가 남았다
		Color beige = new Color(0xC8B080);
		BufferedImage poses = sameClothesPoses();
		Graphics2D g = poses.createGraphics();
		for (int i = 0; i < 6; i++) {
			int cx = (i % 3) * 320 + 160;
			int bottom = (i / 3) * 320 + 300;
			g.setColor(SKIN);
			g.fillRect(cx - 56, bottom - 128, 12, 72);
			g.fillRect(cx + 44, bottom - 128, 12, 72);
			g.setColor(HAIR);
			g.fillRect(cx - 40, bottom - 64, 80, 64);
			g.setColor(beige);
			if (i == 3) {
				g.fillRect(cx - 34, bottom - 60, 34, 50); // 앞다리
				g.fillRect(cx + 6, bottom - 60, 28, 20); // 뒤쪽 허벅지: 짧은 조각
			}
			else {
				g.fillRect(cx - 34, bottom - 60, 68, 50);
			}
		}
		g.dispose();

		BufferedImage sheet = read(processor.spriteSheet(png(poses), candidate()));

		for (int i : new int[] { 4, 11 }) { // 4번째 포즈를 쓰는 칸
			for (int y = CELL - 42; y < CELL - 32; y++) {
				for (int x = CELL / 2 - 22; x < CELL / 2 - 8; x++) { // 시트는 좌우가 뒤집혀 나온다
					assertThat(near(new Color(cell(sheet, i).getRGB(x, y)), beige)).as("칸 %d (%d,%d) 허벅지", i, x, y).isTrue();
				}
			}
		}
	}

	private static boolean skin(int argb) {
		return (argb >>> 24) > 128 && ((argb >> 16) & 0xFF) > 200 && ((argb >> 8) & 0xFF) > 150;
	}

	@Test
	void 몸통이_정지_칸과_너무_다르면_억지로_잇지_않는다() throws IOException {
		// 옷 색이 칸마다 다른 그림: 정지 칸의 상체를 붙이면 위아래가 다른 옷이 된다 → 예전처럼 그 칸 그림을 그대로 쓴다
		BufferedImage sheet = read(processor.spriteSheet(png(poses()), candidate()));

		assertThat(sheet.getRGB(CELL + CELL / 2, CELL - 168 + 85)).isNotEqualTo(sheet.getRGB(CELL / 2, CELL - 168 + 85));
	}

	private static int widthSpan(BufferedImage img, int y) {
		int left = -1;
		int right = -1;
		for (int x = 0; x < img.getWidth(); x++) {
			if ((img.getRGB(x, y) >>> 24) > 128) {
				left = left < 0 ? x : left;
				right = x;
			}
		}
		return right - left + 1;
	}

	private static BufferedImage cell(BufferedImage sheet, int i) {
		return sheet.getSubimage((i % 4) * CELL, (i / 4) * CELL, CELL, CELL);
	}

	/** {왼, 위, 오른(끝+1), 아래(끝+1)} */
	private static int[] box(BufferedImage img) {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				if ((img.getRGB(x, y) >>> 24) >= 128) {
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				}
			}
		}
		return new int[] { minX, minY, maxX + 1, maxY + 1 };
	}

	/** 키의 위 30% 안에서 불투명한 열의 폭 */
	private static int headWidth(BufferedImage img) {
		int[] span = headSpan(img);
		return span[1] - span[0] + 1;
	}

	private static int headCenter(BufferedImage img) {
		int[] span = headSpan(img);
		return (span[0] + span[1]) / 2;
	}

	private static int[] headSpan(BufferedImage img) {
		int[] box = box(img);
		int bottom = box[1] + (int) ((box[3] - box[1]) * 0.3);
		int left = Integer.MAX_VALUE, right = -1;
		for (int y = box[1]; y < bottom; y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				if ((img.getRGB(x, y) >>> 24) >= 128) {
					left = Math.min(left, x);
					right = Math.max(right, x);
				}
			}
		}
		return new int[] { left, right };
	}

	/** 머리 높이 안에서 피부색 픽셀의 가운데 x */
	private static double faceCenter(BufferedImage img) {
		int[] box = box(img);
		int bottom = box[1] + (int) ((box[3] - box[1]) * 0.4);
		long sum = 0;
		int count = 0;
		for (int y = box[1]; y < bottom; y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int argb = img.getRGB(x, y);
				int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
				if ((argb >>> 24) >= 128 && r > 200 && g > 150 && r > b + 30) {
					sum += x;
					count++;
				}
			}
		}
		return (double) sum / count;
	}

	private static boolean near(Color a, Color b) {
		return Math.abs(a.getRed() - b.getRed()) < 40 && Math.abs(a.getGreen() - b.getGreen()) < 40
				&& Math.abs(a.getBlue() - b.getBlue()) < 40;
	}

	private static byte[] png(BufferedImage img) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "png", out);
		return out.toByteArray();
	}

	private static BufferedImage read(byte[] bytes) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(bytes));
	}
}
