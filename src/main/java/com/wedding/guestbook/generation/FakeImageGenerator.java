package com.wedding.guestbook.generation;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

/**
 * 개발용 가짜 생성기. AI 를 호출하지 않고 단색 사람 모양 도트를 그린다.
 * 비용 없이 업로드 → 대기열 → 화면 표시 흐름 전체를 먼저 완성하기 위해 쓴다.
 * 후보 / 스프라이트 두 역할을 모두 할 수 있어서 단계별로 따로 고를 수 있다.
 */
public class FakeImageGenerator implements CandidateGenerator, SpriteSheetGenerator {

	private static final int SIZE = 64;
	private static final Color[] COLORS = { new Color(0xE57373), new Color(0x64B5F6), new Color(0x81C784),
			new Color(0xFFB74D) };

	@Override
	public byte[] generateCandidate(byte[] photo, String photoMimeType, int slot) {
		return png(drawPerson(COLORS[slot % COLORS.length], 0));
	}

	/** AI 처럼 6포즈를 한 장(3열 x 2행, 마젠타 바탕)에. 12칸 배치는 ImagePostProcessor.spriteSheet 가 한다 */
	@Override
	public byte[] generateSpriteSheet(byte[] character) {
		int cell = SIZE * 5;
		int scale = 4;
		int[] steps = { 0, 1, 3, 1, 0, 2 }; // 걷는 느낌만 나도록 포즈마다 다리 간격을 바꾼다
		BufferedImage sheet = new BufferedImage(cell * 3, cell * 2, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = sheet.createGraphics();
		g.setColor(new Color(0xFF00FF));
		g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
		for (int i = 0; i < steps.length; i++) {
			int x = (i % 3) * cell + (cell - SIZE * scale) / 2;
			int y = (i / 3) * cell + (cell - SIZE * scale) / 2;
			g.drawImage(drawPerson(COLORS[0], steps[i]), x, y, SIZE * scale, SIZE * scale, null);
		}
		g.dispose();
		return png(sheet);
	}

	/** 신랑·신부처럼 머리가 큰 꼬마 비율 (머리 폭 23 / 키 54 ≈ 0.43). 비율 검사(headRatioOk)를 통과해야 개발 중에 두 번씩 만들지 않는다 */
	private static BufferedImage drawPerson(Color body, int step) {
		BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setColor(new Color(0x3E2C23));
		g.fillRect(20, 4, 23, 8); //  머리카락
		g.setColor(new Color(0xF2D0B5));
		g.fillRect(22, 12, 19, 14); // 얼굴
		g.setColor(body);
		g.fillRect(20, 26, 24, 18); // 몸
		g.setColor(new Color(0x2B2B2B));
		g.fillRect(24 - step, 44, 6, 14); // 다리
		g.fillRect(34 + step, 44, 6, 14);
		g.dispose();
		return img;
	}

	private static byte[] png(BufferedImage img) {
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			ImageIO.write(img, "png", out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
