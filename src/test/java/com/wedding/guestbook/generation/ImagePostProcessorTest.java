package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class ImagePostProcessorTest {

	private static final int SIZE = ImagePostProcessor.CHARACTER_SIZE;
	private static final Color MAGENTA = new Color(0xFF00FF);
	private static final Color OUTLINE = new Color(0x222222);
	private static final Color PINK = new Color(0xFF69B4); // 핫핑크: 마젠타와의 거리 약 130

	private final ImagePostProcessor processor = new ImagePostProcessor();

	/** Gemini 결과처럼: 1024px 마젠타 배경 가운데에 외곽선 있는 캐릭터 (안쪽에 분홍 옷) */
	private static BufferedImage aiLikeImage() {
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(OUTLINE);
		g.fillRect(400, 200, 224, 640); // 외곽선 겸 몸통
		g.setColor(PINK); // 분홍 옷 — 마젠타 배경과 꽤 비슷하지만 남아야 한다
		g.fillRect(420, 400, 184, 200);
		g.dispose();
		return img;
	}

	@Test
	void 배경을_지우고_캔버스_바닥_가운데에_꽉_차게_줄인다() throws IOException {
		BufferedImage result = read(processor.candidate(png(aiLikeImage())));

		assertThat(result.getWidth()).isEqualTo(SIZE);
		assertThat(result.getHeight()).isEqualTo(SIZE);
		assertThat(alpha(result, 0, 0)).as("모서리 배경은 투명").isZero();
		assertThat(alpha(result, SIZE / 2, SIZE - 1)).as("발(맨 아래 가운데)은 캐릭터").isEqualTo(255);
		assertThat(alpha(result, SIZE / 2, 0)).as("세로가 꽉 차도록 축소").isEqualTo(255);
	}

	@Test
	void 휴대폰_화면_밀도에_맞게_192px_로_저장한다() throws IOException {
		// 하객 화면은 캐릭터를 약 66px 로 그리고 화면 밀도가 3배라 실제로는 약 200픽셀이 보인다
		BufferedImage result = read(processor.candidate(png(aiLikeImage())));

		assertThat(result.getWidth()).isEqualTo(192);
	}

	/**
	 * AI 그림을 그대로 작아진 모습으로: 일정 간격으로 한 픽셀씩 찍어 줄이면(최근접) 얇은 선이나 한 칸짜리 입이 사라진다.
	 * 주변 픽셀을 섞어 줄이면 가는 무늬는 중간색으로 남는다.
	 */
	@Test
	void 줄일_때_주변_픽셀을_섞어_부드럽게_줄인다() throws IOException {
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(OUTLINE);
		g.fillRect(256, 0, 512, 1024); // 세로로 꽉 찬 캐릭터
		for (int y = 0; y < 1024; y += 4) { // 그 위에 2px 흰 줄무늬 (가는 무늬)
			g.setColor(Color.WHITE);
			g.fillRect(260, y, 504, 2);
		}
		g.dispose();

		BufferedImage result = read(processor.candidate(png(img)));

		int middle = result.getRGB(SIZE / 2, SIZE / 2) & 0xFF;
		assertThat(middle).as("흰 줄과 어두운 바탕이 섞인 중간 밝기").isBetween(70, 200);
	}

	@Test
	void 외곽선_안쪽의_분홍_옷은_남긴다() throws IOException {
		BufferedImage result = read(processor.candidate(png(aiLikeImage())));

		// 원본 옷 (420~604, 400~600) → 캔버스에서 위에서 약 47% 지점의 가운데
		assertThat(alpha(result, SIZE / 2, SIZE * 30 / 64)).isEqualTo(255);
	}

	@Test
	void 캐릭터_안에_갇힌_배경도_지운다() throws IOException {
		// 팔과 몸 사이처럼 외곽선에 둘러싸여 테두리에서 번져 들어갈 수 없는 배경
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(OUTLINE);
		g.fillRect(400, 200, 224, 640);
		g.setColor(new Color(0xF80AF5)); // AI 그림의 배경은 색이 살짝 흔들린다
		g.fillRect(440, 400, 144, 200);
		g.dispose();

		BufferedImage result = read(processor.candidate(png(img)));

		assertThat(alpha(result, SIZE / 2, SIZE * 30 / 64)).as("갇힌 배경은 투명").isZero();
		assertThat(alpha(result, SIZE / 2, SIZE - 1)).as("캐릭터 아래쪽은 그대로").isEqualTo(255);
	}

	/**
	 * 실제 Gemini 결과(JPEG)에서 머리카락과 팔 사이 갇힌 배경을 지운 뒤에도 그 둘레에 보라 줄이 남았다.
	 * 갇힌 배경 둘레도 바깥 가장자리처럼 물든 마젠타를 빼야 한다.
	 */
	@Test
	void 갇힌_배경_둘레에_물든_마젠타_빛도_뺀다() throws IOException {
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(OUTLINE);
		g.fillRect(400, 200, 224, 640);
		g.setColor(new Color(150, 40, 160)); // 어두운 머리카락과 마젠타가 섞인 보라 (갇힌 틈의 둘레, JPEG 에서 1~3px)
		g.fillRect(437, 397, 150, 206);
		g.setColor(new Color(0xF80AF5)); // 갇힌 배경
		g.fillRect(440, 400, 144, 200);
		g.dispose();

		BufferedImage result = read(processor.candidate(png(img)));

		assertNoVisibleMagentaTint(result);
	}

	/** 사진의 그늘·조명 때문에 AI 가 피부를 어둡고 노랗게 그리는 경향이 있어, 피부색만 살짝(0.18) 밝힌다 */
	@Test
	void 피부색만_살짝_밝히고_다른_색은_그대로_둔다() throws IOException {
		Color skin = new Color(0xFAD3B4); // 실제 후보들의 피부 (신부 #FDE6D5 보다 어둡고 노랗다)
		Color hair = new Color(0x3A2A20);
		Color shirt = new Color(0x2040C0);
		Color white = Color.WHITE;
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(hair);
		g.fillRect(312, 32, 400, 240);
		g.setColor(skin);
		g.fillRect(312, 272, 400, 240);
		g.setColor(shirt);
		g.fillRect(312, 512, 400, 240);
		g.setColor(white);
		g.fillRect(312, 752, 400, 240);
		g.dispose();

		BufferedImage result = read(processor.candidate(png(img)));
		int skinY = SIZE * 3 / 8; // 위에서부터 머리(1/4) → 피부(1/4) …, 줄인 뒤 각 띠의 가운데

		// 0.18 만큼 흰색 쪽으로 (빨강은 절반만): (250, 211, 180) → (250, 219, 194)
		assertThat(rgb(result, SIZE / 2, skinY)).as("피부").containsExactly(250, 219, 194);
		assertThat(rgb(result, SIZE / 2, SIZE / 8)).as("머리는 그대로").containsExactly(0x3A, 0x2A, 0x20);
		assertThat(rgb(result, SIZE / 2, SIZE * 5 / 8)).as("파란 옷은 그대로").containsExactly(0x20, 0x40, 0xC0);
		assertThat(rgb(result, SIZE / 2, SIZE * 7 / 8)).as("흰 옷은 그대로").containsExactly(255, 255, 255);
	}

	private static int[] rgb(BufferedImage img, int x, int y) {
		int argb = img.getRGB(x, y);
		return new int[] { (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF };
	}

	private static void assertNoVisibleMagentaTint(BufferedImage result) {
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int argb = result.getRGB(x, y);
				int a = (argb >>> 24) & 0xFF;
				int r = (argb >> 16) & 0xFF;
				int gr = (argb >> 8) & 0xFF;
				int b = argb & 0xFF;
				if (a > 128) {
					boolean magentaTint = Math.abs(r - b) < 40 && Math.min(r, b) - gr > 40;
					assertThat(magentaTint).as("(%d, %d) 의 색 (%d, %d, %d)", x, y, r, gr, b).isFalse();
				}
			}
		}
	}

	/**
	 * 투명 픽셀의 색은 검정(0,0,0)이라, 그냥 섞어 줄이면 외곽에 검은 테두리가 생긴다.
	 * 투명도를 곱한 상태(premultiplied)로 섞으면 투명 픽셀은 색에 영향을 주지 않는다.
	 */
	@Test
	void 줄일_때_가장자리에_검은_테두리가_생기지_않는다() throws IOException {
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(Color.WHITE); // 흰 캐릭터 (외곽선 없음)
		g.fillOval(300, 100, 424, 860);
		g.dispose();

		BufferedImage result = read(processor.candidate(png(img)));

		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int argb = result.getRGB(x, y);
				if (((argb >>> 24) & 0xFF) > 0) {
					assertThat(argb & 0xFF).as("(%d, %d) 의 밝기", x, y).isGreaterThan(200);
				}
			}
		}
	}

	/**
	 * AI 는 캐릭터 가장자리를 배경 마젠타와 섞어 칠한다 (흰 베일 → 연보라, 검은 외곽선 → 보라).
	 * 배경으로 지우기엔 마젠타와 멀어서 남는데, 그대로 두면 캐릭터 둘레에 보라색 테두리가 보인다.
	 */
	@Test
	void 가장자리에_물든_마젠타_빛을_뺀다() throws IOException {
		BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 1024, 1024);
		g.setColor(new Color(244, 181, 246)); // 흰색과 마젠타가 섞인 가장자리 (실제 신부 베일에서 나온 색)
		g.fillRect(296, 96, 432, 868);
		g.setColor(Color.WHITE);
		g.fillRect(300, 100, 424, 860);
		g.setColor(PINK); // 가장자리에 닿아 있어도 진짜 분홍 옷은 그대로여야 한다
		g.fillRect(300, 700, 424, 260);
		g.dispose();

		BufferedImage result = read(processor.candidate(png(img)));

		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int argb = result.getRGB(x, y);
				int a = (argb >>> 24) & 0xFF;
				int r = (argb >> 16) & 0xFF;
				int gr = (argb >> 8) & 0xFF;
				int b = argb & 0xFF;
				if (a > 128) {
					// 눈에 띄는 보라 (분홍 옷과 흰 가장자리가 줄이면서 섞인 옅은 중간색은 정상)
					boolean magentaTint = Math.abs(r - b) < 40 && Math.min(r, b) - gr > 40;
					assertThat(magentaTint).as("(%d, %d) 의 색 (%d, %d, %d)", x, y, r, gr, b).isFalse();
				}
			}
		}
		int pink = result.getRGB(SIZE / 2, SIZE - 3);
		assertThat((pink >> 8) & 0xFF).as("분홍 옷의 초록 성분은 그대로 (약 0x69)").isBetween(0x50, 0x80);
	}

	@Test
	void 이미_작은_이미지는_키우지_않는다() throws IOException {
		BufferedImage small = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = small.createGraphics();
		g.setColor(OUTLINE);
		g.fillRect(20, 10, 20, 40); // 20x40 캐릭터, 배경 투명 (가짜 생성기 같은 작은 그림)
		g.dispose();

		BufferedImage result = read(processor.candidate(png(small)));

		assertThat(alpha(result, SIZE / 2, SIZE - 1)).isEqualTo(255);
		assertThat(alpha(result, SIZE / 2, SIZE - 1 - 40)).as("높이 40 그대로, 그 위는 투명").isZero();
	}

	@Test
	void 작은_스프라이트시트는_도트가_흐려지지_않게_키운다() throws IOException {
		BufferedImage sheet = new BufferedImage(256, 192, BufferedImage.TYPE_INT_ARGB);
		sheet.setRGB(0, 0, 0xFF112233);
		sheet.setRGB(1, 0, 0xFFAABBCC);

		BufferedImage result = read(processor.spriteSheet(png(sheet)));

		assertThat(result.getWidth()).isEqualTo(SIZE * ImagePostProcessor.SPRITE_COLUMNS);
		assertThat(result.getHeight()).isEqualTo(SIZE * ImagePostProcessor.SPRITE_ROWS);
		int scale = SIZE / 64;
		assertThat(result.getRGB(scale - 1, 0)).as("첫 도트 색이 섞이지 않음").isEqualTo(0xFF112233);
		assertThat(result.getRGB(scale, 0)).as("둘째 도트 색이 섞이지 않음").isEqualTo(0xFFAABBCC);
	}

	@Test
	void 캐릭터가_없으면_실패한다() {
		BufferedImage empty = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = empty.createGraphics();
		g.setColor(MAGENTA);
		g.fillRect(0, 0, 100, 100);
		g.dispose();

		assertThatThrownBy(() -> processor.candidate(png(empty))).isInstanceOf(IllegalStateException.class);
	}

	private static int alpha(BufferedImage img, int x, int y) {
		return (img.getRGB(x, y) >>> 24) & 0xFF;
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
