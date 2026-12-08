package com.wedding.guestbook.generation;

import java.awt.image.BufferedImage;

/**
 * 머리 크기를 하나의 비율(신랑과 같은 머리 폭 / 키 = {@link ImagePostProcessor#TARGET_HEAD_RATIO})로 맞춘다.
 *
 * <p>AI 는 프롬프트로 비율을 숫자로 줘도 하객마다 0.40 ~ 0.44 로 제각각 그렸다 (2026-12-08). 정원에서 하객들이 나란히 서면
 * 머리통 크기 차이가 눈에 띄어서, 신랑 머리를 줄일 때처럼 그림을 직접 고친다.
 *
 * <ul>
 * <li>목 위(머리)만 가로·세로 같은 배율로 키우거나 줄인다. 몸은 그대로라 옷과 다리는 바뀌지 않는다. 기준점은 목 가운데.
 * <li>목 바로 아래 띠({@link #BLEND})에서는 가로 배율을 머리 배율에서 1 로 서서히 바꾼다. 어깨 밑으로 내려온 긴 머리가
 *     목 줄에서 계단처럼 끊기지 않게.
 * <li>비율이 범위({@link ImagePostProcessor#headRatioOk}) 밖이면 고치지 않는다. 크게 틀린 그림을 억지로 늘리면 일그러지고,
 *     처리기가 그 비율을 보고 한 장 더 만든다.
 * </ul>
 *
 * <p>배율 계산: 머리 폭 w, 키 H, 목 높이 n 일 때 머리를 s 배 하면 폭 w·s, 키 (H - n) + n·s.
 * w·s / ((H - n) + n·s) = 목표 를 s 에 대해 풀면 s = 목표·(H - n) / (w - 목표·n).
 */
final class HeadNormalizer {

	/** 목을 찾는 범위: 키의 위에서 30% ~ 50% 중 가장 좁은 줄 (신랑은 39%) */
	private static final double NECK_FROM = 0.30;
	private static final double NECK_TO = 0.50;
	/** 목 아래에서 배율이 1 로 돌아오는 띠의 높이 (키에 대한 비율) */
	static final double BLEND = 0.08;

	private HeadNormalizer() {
	}

	/** @param body 캐릭터만 잘라 낸 그림 (cropToContent 결과) */
	static BufferedImage normalize(BufferedImage body) {
		int height = body.getHeight();
		int[] head = WalkSheetAssembler.headSpan(body);
		double ratio = (double) head[2] / height;
		if (!ImagePostProcessor.headRatioOk(ratio)) {
			return body;
		}
		int neck = neckRow(body);
		double target = ImagePostProcessor.TARGET_HEAD_RATIO;
		double s = target * (height - neck) / (head[2] - target * neck);
		if (Math.abs(s - 1) < 0.005) {
			return body;
		}
		return ImagePostProcessor.cropToContent(scaleHead(body, neck, neckCenter(body, neck), s));
	}

	private static BufferedImage scaleHead(BufferedImage body, int neck, double centerX, double s) {
		int width = body.getWidth();
		int height = body.getHeight();
		int blend = Math.max(1, (int) Math.round(height * BLEND));
		double headHeight = neck * s;
		int outWidth = (int) Math.ceil(width * Math.max(s, 1)) + 2;
		int outHeight = (int) Math.round(headHeight) + (height - neck);
		double outCenterX = centerX + (outWidth - width) / 2.0;

		BufferedImage out = new BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < outHeight; y++) {
			double sourceY;
			double scaleX;
			if (y < headHeight) {
				sourceY = y / s;
				scaleX = s;
			}
			else {
				sourceY = y - headHeight + neck;
				double t = Math.min(1, (y - headHeight) / blend);
				scaleX = s + (1 - s) * t;
			}
			for (int x = 0; x < outWidth; x++) {
				double sourceX = centerX + (x + 0.5 - outCenterX) / scaleX - 0.5;
				out.setRGB(x, y, sample(body, sourceX, sourceY));
			}
		}
		return out;
	}

	/** 목: 키의 30% ~ 50% 사이에서 채워진 폭이 가장 좁은 줄 (같으면 위쪽) */
	static int neckRow(BufferedImage body) {
		int height = body.getHeight();
		int best = (int) (height * NECK_FROM);
		int bestWidth = Integer.MAX_VALUE;
		for (int y = (int) (height * NECK_FROM); y < (int) (height * NECK_TO); y++) {
			int[] span = span(body, y);
			int w = span == null ? Integer.MAX_VALUE : span[1] - span[0] + 1;
			if (w < bestWidth) {
				bestWidth = w;
				best = y;
			}
		}
		return best;
	}

	private static double neckCenter(BufferedImage body, int neck) {
		int[] span = span(body, neck);
		return span == null ? body.getWidth() / 2.0 : (span[0] + span[1] + 1) / 2.0;
	}

	private static int[] span(BufferedImage img, int y) {
		int left = -1;
		int right = -1;
		for (int x = 0; x < img.getWidth(); x++) {
			if ((img.getRGB(x, y) >>> 24) >= 16) {
				if (left < 0) {
					left = x;
				}
				right = x;
			}
		}
		return left < 0 ? null : new int[] { left, right };
	}

	/** 쌍선형 보간. 투명도를 곱한 값으로 섞어야 가장자리에 투명 픽셀의 검정이 번지지 않는다 */
	private static int sample(BufferedImage img, double x, double y) {
		int x0 = (int) Math.floor(x);
		int y0 = (int) Math.floor(y);
		double fx = x - x0;
		double fy = y - y0;
		double a = 0;
		double r = 0;
		double g = 0;
		double b = 0;
		for (int dy = 0; dy <= 1; dy++) {
			for (int dx = 0; dx <= 1; dx++) {
				double weight = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy);
				int px = x0 + dx;
				int py = y0 + dy;
				if (weight == 0 || px < 0 || py < 0 || px >= img.getWidth() || py >= img.getHeight()) {
					continue;
				}
				int argb = img.getRGB(px, py);
				double alpha = (argb >>> 24) / 255.0;
				a += weight * alpha;
				r += weight * alpha * ((argb >> 16) & 0xFF);
				g += weight * alpha * ((argb >> 8) & 0xFF);
				b += weight * alpha * (argb & 0xFF);
			}
		}
		if (a <= 0) {
			return 0;
		}
		int alpha = (int) Math.round(Math.min(1, a) * 255);
		return alpha << 24 | clamp(r / a) << 16 | clamp(g / a) << 8 | clamp(b / a);
	}

	private static int clamp(double v) {
		return (int) Math.max(0, Math.min(255, Math.round(v)));
	}
}
