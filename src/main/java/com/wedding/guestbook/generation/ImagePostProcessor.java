package com.wedding.guestbook.generation;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Component;

/**
 * 생성기 결과를 항상 같은 형식으로 맞춘다. 어떤 생성기를 쓰든 이 단계를 거친다.
 *
 * <p>후보: 배경 제거 → 캐릭터 영역만 자르기 → 192x192 안에 발이 바닥에 닿게 부드럽게 줄여 배치
 * <p>스프라이트시트: 4x3 시트 크기로 맞추기 (TODO: 프레임 정렬은 걷기 시트 생성기를 정한 뒤 추가)
 *
 * <p>AI 그림은 "픽셀 아트" 스타일이지만 진짜 작은 도트가 아니라 1024px 그림이다. 64px 진짜 도트로 줄이면
 * 얼굴 같은 세밀한 곳이 깨져서, AI 그림이 그대로 작아진 모습이 되도록 화면 밀도에 맞는 크기로 부드럽게 줄인다.
 */
@Component
public class ImagePostProcessor {

	/**
	 * 캐릭터 한 칸의 크기(px). 하객 화면은 캐릭터를 약 66px(화면 폭의 17%)로 그리고, 휴대폰 화면 밀도가 3배라
	 * 실제로는 약 200픽셀이 보인다. 그보다 작으면 늘려서 흐려지고, 크면 파일만 커진다.
	 */
	public static final int CHARACTER_SIZE = 192;
	public static final int SPRITE_COLUMNS = 4;
	public static final int SPRITE_ROWS = 3;

	/** 배경색과 이 거리(RGB) 안이면 배경으로 본다. AI 이미지는 배경색이 미세하게 흔들려서 여유를 둔다 */
	private static final int BACKGROUND_TOLERANCE = 90;
	/**
	 * 테두리와 이어지지 않은(캐릭터 안에 갇힌) 배경은 이 거리 안이면 지운다. 팔과 몸 사이, 머리카락과 어깨 사이 같은 곳.
	 * 옷 색과 헷갈리지 않게 BACKGROUND_TOLERANCE 보다 좁게 잡는다 (핫핑크와 마젠타의 거리는 약 130).
	 */
	private static final int ENCLOSED_TOLERANCE = 60;
	private static final int TRANSPARENT = 0x00000000;
	/** 배경과 맞닿은 가장자리로 보는 거리(px, 원본 기준). AI 와 JPG 압축이 섞어 칠한 폭 */
	private static final int SPILL_EDGE = 3;
	/** 빨강과 파랑이 이만큼 비슷하고, 초록보다 이만큼 높으면 "마젠타에 물든" 픽셀로 본다 */
	private static final int SPILL_HUE_TOLERANCE = 40;
	private static final int SPILL_MIN = 20;


	public byte[] candidate(byte[] image) {
		BufferedImage src = toArgb(read(image));
		removeBackground(src);
		BufferedImage fitted = fitBottomCenter(cropToContent(src), CHARACTER_SIZE);
		brightenSkin(fitted);
		return png(fitted);
	}

	/**
	 * 피부를 흰색 쪽으로 이만큼 끌어올린다. AI 는 사진의 그늘·조명 때문에 피부를 신랑·신부보다 어둡고 노랗게 그리는 경향이 있고,
	 * 프롬프트로 "밝게, 색 코드 #FDE4D2" 를 줘도 거의 따르지 않았다. 0.45 는 너무 하얗고 0.28 도 하얘서 0.18 로 정했다.
	 */
	static final double SKIN_LIGHTEN = 0.18;

	/**
	 * 피부색 범위(주황 계열 색상, 낮은 채도, 밝음, 빨강 > 초록 > 파랑)의 픽셀만 밝힌다. 빨강은 절반만 올려 노란기를 뺀다.
	 * 머리카락(어두움), 파랑·흰 옷(색상·채도가 다름)은 건드리지 않는다. 베이지 옷이나 금발은 피부와 색이 겹쳐 같이 살짝 밝아질 수 있다.
	 * 후보에만 한다 — 걷기 시트는 이미 밝힌 후보로 만들어서 두 번 하면 안 된다.
	 */
	static void brightenSkin(BufferedImage img) {
		float[] hsb = new float[3];
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int argb = img.getRGB(x, y);
				int r = (argb >> 16) & 0xFF;
				int g = (argb >> 8) & 0xFF;
				int b = argb & 0xFF;
				if (alpha(argb) == 0 || !(r > g && g > b)) {
					continue;
				}
				java.awt.Color.RGBtoHSB(r, g, b, hsb);
				boolean skin = hsb[0] >= 0.02f && hsb[0] <= 0.11f && hsb[1] >= 0.12f && hsb[1] <= 0.45f && hsb[2] >= 0.55f;
				if (skin) {
					int nr = (int) Math.round(r + (255 - r) * SKIN_LIGHTEN / 2);
					int ng = (int) Math.round(g + (255 - g) * SKIN_LIGHTEN);
					int nb = (int) Math.round(b + (255 - b) * SKIN_LIGHTEN);
					img.setRGB(x, y, (argb & 0xFF000000) | (nr << 16) | (ng << 8) | nb);
				}
			}
		}
	}

	public byte[] spriteSheet(byte[] image) {
		return png(resize(toArgb(read(image)), CHARACTER_SIZE * SPRITE_COLUMNS, CHARACTER_SIZE * SPRITE_ROWS));
	}

	/**
	 * 1) 테두리에서 시작해 배경색과 비슷한 픽셀을 따라가며(flood fill) 투명하게 만든다.
	 * 2) 그래도 남은 픽셀 중 배경색과 아주 가까운 것(갇힌 배경)도 지운다.
	 * 3) 배경이 마젠타면 가장자리(바깥 + 갇힌 틈 둘레)에 물든 마젠타 빛을 뺀다 (removeMagentaSpill).
	 * 배경을 마젠타로 요청하는 이유가 "옷에 거의 안 쓰이는 색" 이라서, 2) 가 옷을 지울 일은 드물다.
	 */
	static void removeBackground(BufferedImage img) {
		int w = img.getWidth();
		int h = img.getHeight();
		int background = img.getRGB(0, 0); // 왼쪽 위 모서리를 배경색으로 본다
		boolean[] visited = new boolean[w * h];
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		for (int x = 0; x < w; x++) {
			queue.add(new int[] { x, 0 });
			queue.add(new int[] { x, h - 1 });
		}
		for (int y = 0; y < h; y++) {
			queue.add(new int[] { 0, y });
			queue.add(new int[] { w - 1, y });
		}

		while (!queue.isEmpty()) {
			int[] p = queue.poll();
			int x = p[0];
			int y = p[1];
			if (x < 0 || y < 0 || x >= w || y >= h || visited[y * w + x]) {
				continue;
			}
			visited[y * w + x] = true;
			if (!isBackground(img.getRGB(x, y), background)) {
				continue;
			}
			img.setRGB(x, y, TRANSPARENT);
			queue.add(new int[] { x + 1, y });
			queue.add(new int[] { x - 1, y });
			queue.add(new int[] { x, y + 1 });
			queue.add(new int[] { x, y - 1 });
		}

		if (alpha(background) < 16) {
			return; // 투명 배경이면 색으로 비교하지 않는다 (아래 isBackground 설명 참고)
		}
		// 갇힌 배경을 번짐 빼기보다 먼저 지운다: 그래야 번짐 빼기가 갇힌 틈의 둘레도 "가장자리" 로 보고 보라 줄을 지운다
		// (순서가 반대였을 때 실제 후보의 머리카락과 팔 사이에 보라 줄이 남았다)
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int argb = img.getRGB(x, y);
				if (alpha(argb) >= 16 && distanceSquared(argb, background) <= ENCLOSED_TOLERANCE * ENCLOSED_TOLERANCE) {
					img.setRGB(x, y, TRANSPARENT);
				}
			}
		}
		if (isMagentaTint(background, 100)) {
			removeMagentaSpill(img);
		}
	}

	/**
	 * 3) 가장자리의 마젠타 번짐 빼기 (despill). AI 는 캐릭터 가장자리를 배경과 섞어 칠해서, 흰 베일 둘레는 연보라,
	 * 검은 외곽선 둘레는 보라가 된다. 배경과는 멀어서 1), 2) 에서 안 지워지고 보라색 테두리로 남는다.
	 *
	 * <p>배경과 맞닿은 가장자리(SPILL_EDGE px 안)에서 "빨강≈파랑 > 초록" 인 픽셀만, 물든 양(min(빨강, 파랑) - 초록)만큼
	 * 빨강과 파랑을 빼고 그만큼 투명하게 한다. 연보라(244,181,246) → 회색빛 흰색, 보라 외곽선 → 검정.
	 * 핫핑크처럼 빨강과 파랑 차이가 큰 진짜 분홍은 건드리지 않는다. 안쪽 픽셀도 건드리지 않는다.
	 */
	private static void removeMagentaSpill(BufferedImage img) {
		int w = img.getWidth();
		int h = img.getHeight();
		// 투명 픽셀에서 SPILL_EDGE 칸 안쪽까지 "가장자리" 로 표시한다 (한 칸씩 SPILL_EDGE 번 넓힌다).
		// 대각선까지 8방향으로 넓힌다 — 상하좌우로만 넓히면 모서리 픽셀은 거리가 두 배로 세어져 갇힌 틈 모서리에 보라 점이 남았다
		boolean[] edge = new boolean[w * h];
		for (int i = 0; i < w * h; i++) {
			edge[i] = alpha(img.getRGB(i % w, i / w)) < 16;
		}
		for (int step = 0; step < SPILL_EDGE; step++) {
			boolean[] grown = edge.clone();
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					if (edge[y * w + x]) {
						for (int dy = -1; dy <= 1; dy++) {
							for (int dx = -1; dx <= 1; dx++) {
								int nx = x + dx;
								int ny = y + dy;
								if (nx >= 0 && ny >= 0 && nx < w && ny < h) {
									grown[ny * w + nx] = true;
								}
							}
						}
					}
				}
			}
			edge = grown;
		}

		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int argb = img.getRGB(x, y);
				if (!edge[y * w + x] || alpha(argb) < 16 || !isMagentaTint(argb, SPILL_MIN)) {
					continue;
				}
				int r = (argb >> 16) & 0xFF;
				int g = (argb >> 8) & 0xFF;
				int b = argb & 0xFF;
				int spill = Math.min(r, b) - g;
				int a = alpha(argb) * (255 - spill) / 255;
				img.setRGB(x, y, (a << 24) | ((r - spill) << 16) | (g << 8) | (b - spill));
			}
		}
	}

	/** 빨강과 파랑이 비슷하고(차이 SPILL_HUE_TOLERANCE 미만), 둘 다 초록보다 minExcess 이상 높은 색 */
	private static boolean isMagentaTint(int argb, int minExcess) {
		int r = (argb >> 16) & 0xFF;
		int g = (argb >> 8) & 0xFF;
		int b = argb & 0xFF;
		return Math.abs(r - b) < SPILL_HUE_TOLERANCE && Math.min(r, b) - g > minExcess;
	}

	private static boolean isBackground(int argb, int background) {
		if (alpha(argb) < 16) {
			return true; // 이미 투명한 픽셀 (fake 생성기, 투명 배경 PNG)
		}
		if (alpha(background) < 16) {
			// 배경이 투명이면 색은 비교하지 않는다. 투명 픽셀의 RGB 는 보통 검정(0,0,0)이라
			// 색으로 비교하면 어두운 외곽선까지 배경으로 지워진다
			return false;
		}
		return distanceSquared(argb, background) <= BACKGROUND_TOLERANCE * BACKGROUND_TOLERANCE;
	}

	/** 두 색의 RGB 거리의 제곱 (제곱근을 피하려고 기준값도 제곱해서 비교한다) */
	private static int distanceSquared(int a, int b) {
		int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
		int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
		int db = (a & 0xFF) - (b & 0xFF);
		return dr * dr + dg * dg + db * db;
	}

	/** 투명하지 않은 픽셀을 모두 감싸는 가장 작은 사각형으로 자른다 */
	static BufferedImage cropToContent(BufferedImage img) {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				if (alpha(img.getRGB(x, y)) >= 16) {
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				}
			}
		}
		if (maxX < 0) {
			throw new IllegalStateException("배경을 지우고 나니 캐릭터가 남지 않았습니다");
		}
		return img.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);
	}

	/**
	 * size x size 캔버스 안에 비율을 유지해 넣는다. 가로는 가운데, 세로는 바닥에 붙인다
	 * (하객 화면이 캐릭터의 발 위치를 기준점으로 쓰기 때문). 이미 작으면 키우지 않는다(도트가 뭉개짐).
	 */
	static BufferedImage fitBottomCenter(BufferedImage img, int size) {
		double scale = Math.min(1.0, Math.min((double) size / img.getWidth(), (double) size / img.getHeight()));
		int w = Math.max(1, (int) Math.round(img.getWidth() * scale));
		int h = Math.max(1, (int) Math.round(img.getHeight() * scale));
		BufferedImage scaled = resize(img, w, h);

		BufferedImage canvas = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		int offsetX = (size - w) / 2;
		int offsetY = size - h;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				canvas.setRGB(offsetX + x, offsetY + y, scaled.getRGB(x, y));
			}
		}
		return canvas;
	}

	/**
	 * 줄일 때는 부드럽게(주변 픽셀을 섞어서), 키울 때는 최근접으로.
	 * 줄일 때 섞어야 가는 선과 한 칸짜리 입이 사라지지 않는다. 키울 때 섞으면 작은 도트(가짜 생성기, 임시 그림)가 흐려진다.
	 */
	static BufferedImage resize(BufferedImage src, int width, int height) {
		if (width < src.getWidth() || height < src.getHeight()) {
			return resizeSmooth(src, width, height);
		}
		return resizeNearest(src, width, height);
	}

	/**
	 * 부드러운 축소. 한 번에 크게 줄이면(1024 → 192) 쌍선형 보간도 픽셀을 건너뛰어 거칠어지므로,
	 * 절반씩 여러 번 줄인 뒤 마지막에 목표 크기로 맞춘다.
	 *
	 * <p>투명도를 곱한 형식(ARGB_PRE)으로 섞는다. 그냥 섞으면 투명 픽셀의 색(보통 검정)이 섞여 외곽에 검은 테두리가 생긴다.
	 */
	static BufferedImage resizeSmooth(BufferedImage src, int width, int height) {
		BufferedImage current = convert(src, BufferedImage.TYPE_INT_ARGB_PRE);
		while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
			current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
		}
		if (current.getWidth() != width || current.getHeight() != height) {
			current = draw(current, width, height);
		}
		return convert(current, BufferedImage.TYPE_INT_ARGB);
	}

	private static BufferedImage draw(BufferedImage src, int width, int height) {
		BufferedImage dst = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
		Graphics2D g = dst.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(src, 0, 0, width, height, null);
		g.dispose();
		return dst;
	}

	private static BufferedImage convert(BufferedImage src, int type) {
		if (src.getType() == type) {
			return src;
		}
		BufferedImage dst = new BufferedImage(src.getWidth(), src.getHeight(), type);
		Graphics2D g = dst.createGraphics();
		g.setComposite(AlphaComposite.Src); // 투명도를 그대로 옮긴다 (아래 그림과 합성하지 않음)
		g.drawImage(src, 0, 0, null);
		g.dispose();
		return dst;
	}

	/** 최근접 이웃: 결과 픽셀마다 원본에서 가장 가까운 픽셀 하나를 그대로 가져온다 (도트가 흐려지지 않음) */
	static BufferedImage resizeNearest(BufferedImage src, int width, int height) {
		if (src.getWidth() == width && src.getHeight() == height) {
			return src;
		}
		BufferedImage dst = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < height; y++) {
			int sy = Math.min(src.getHeight() - 1, (int) ((y + 0.5) * src.getHeight() / height));
			for (int x = 0; x < width; x++) {
				int sx = Math.min(src.getWidth() - 1, (int) ((x + 0.5) * src.getWidth() / width));
				dst.setRGB(x, y, src.getRGB(sx, sy));
			}
		}
		return dst;
	}

	private static int alpha(int argb) {
		return (argb >>> 24) & 0xFF;
	}

	/** 어떤 형식이든 ARGB 로 바꿔서 투명도를 다룰 수 있게 한다 */
	private static BufferedImage toArgb(BufferedImage src) {
		if (src.getType() == BufferedImage.TYPE_INT_ARGB) {
			return src;
		}
		BufferedImage dst = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
		dst.getGraphics().drawImage(src, 0, 0, null);
		return dst;
	}

	private static BufferedImage read(byte[] bytes) {
		try {
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
			if (img == null) {
				throw new IllegalArgumentException("이미지를 읽을 수 없습니다");
			}
			return img;
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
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
