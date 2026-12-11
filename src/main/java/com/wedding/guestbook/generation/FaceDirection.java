package com.wedding.guestbook.generation;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * 캐릭터 얼굴이 어느 쪽을 보는지: 얼굴 피부의 가운데가 머리 전체의 가운데에서 얼마나 치우쳤나.
 *
 * <p>비스듬히 왼쪽을 보는 캐릭터는 얼굴이 머리의 왼쪽에 그려진다 (반대쪽은 머리카락과 귀).
 * 실제 하객 11명을 재 보니 왼쪽을 보면 -0.06 ~ -0.11, 오른쪽을 보면 +0.09 로 또렷이 갈렸다.
 */
final class FaceDirection {

	/** 이보다 작게 치우쳤으면 정면으로 보고 판단하지 않는다 (머리 폭에 대한 비율) */
	private static final double MIN_OFFSET = 0.03;
	/** 얼굴이 있는 높이: 키의 16% ~ 36% (앞머리 아래 ~ 턱) */
	private static final double FACE_FROM = 0.16;
	private static final double FACE_TO = 0.36;
	/** 피부가 이 넓이(머리 폭의 제곱에 대한 비율)보다 적으면 얼굴을 못 찾은 것으로 본다 */
	private static final double MIN_SKIN = 0.03;

	enum Side { LEFT, RIGHT, UNKNOWN }

	private FaceDirection() {
	}

	static Side of(BufferedImage img) {
		BufferedImage body = ImagePostProcessor.cropToContent(img);
		int[] head = WalkSheetAssembler.headSpan(body);
		int from = (int) (body.getHeight() * FACE_FROM);
		int to = (int) (body.getHeight() * FACE_TO);
		int[] skinPerColumn = new int[body.getWidth()];
		float[] hsb = new float[3];
		for (int y = from; y < to; y++) {
			for (int x = 0; x < body.getWidth(); x++) {
				if (isSkin(body.getRGB(x, y), hsb)) {
					skinPerColumn[x]++;
				}
			}
		}
		int skin = Arrays.stream(skinPerColumn).sum();
		if (skin < MIN_SKIN * head[2] * head[2]) {
			return Side.UNKNOWN;
		}
		double offset = (medianColumn(skinPerColumn, skin) - (head[0] + head[1]) / 2.0) / head[2];
		if (Math.abs(offset) < MIN_OFFSET) {
			return Side.UNKNOWN;
		}
		return offset < 0 ? Side.LEFT : Side.RIGHT;
	}

	private static int medianColumn(int[] perColumn, int total) {
		int seen = 0;
		for (int x = 0; x < perColumn.length; x++) {
			seen += perColumn[x];
			if (seen * 2 >= total) {
				return x;
			}
		}
		return perColumn.length - 1;
	}

	private static boolean isSkin(int argb, float[] hsb) {
		int r = (argb >> 16) & 0xFF;
		int g = (argb >> 8) & 0xFF;
		int b = argb & 0xFF;
		if ((argb >>> 24) < 128 || !(r > g && g > b)) {
			return false;
		}
		Color.RGBtoHSB(r, g, b, hsb);
		return hsb[0] >= 0.01f && hsb[0] <= 0.12f && hsb[1] >= 0.08f && hsb[1] <= 0.55f && hsb[2] >= 0.55f;
	}
}
