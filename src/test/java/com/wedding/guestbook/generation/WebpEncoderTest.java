package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class WebpEncoderTest {

	@Test
	void PNG_를_WebP_파일로_바꾼다() throws IOException {
		byte[] webp = WebpEncoder.lossless(png(sample()));

		assertThat(new String(Arrays.copyOfRange(webp, 0, 4), StandardCharsets.US_ASCII)).isEqualTo("RIFF");
		assertThat(new String(Arrays.copyOfRange(webp, 8, 12), StandardCharsets.US_ASCII)).isEqualTo("WEBP");
	}

	@Test
	void 무손실이라_투명도까지_픽셀이_그대로다() throws IOException {
		BufferedImage original = sample();

		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(WebpEncoder.lossless(png(original))));

		assertThat(decoded.getWidth()).isEqualTo(original.getWidth());
		assertThat(decoded.getHeight()).isEqualTo(original.getHeight());
		for (int y = 0; y < original.getHeight(); y++) {
			for (int x = 0; x < original.getWidth(); x++) {
				int expected = original.getRGB(x, y);
				int actual = decoded.getRGB(x, y);
				if ((expected >>> 24) == 0) {
					assertThat(actual >>> 24).as("(%d,%d) 투명", x, y).isZero(); // 완전 투명이면 색 값은 상관없다
				}
				else {
					assertThat(actual).as("(%d,%d)", x, y).isEqualTo(expected);
				}
			}
		}
	}

	@Test
	void 이미지가_아니면_예외() {
		assertThatThrownBy(() -> WebpEncoder.lossless(new byte[] { 1, 2, 3 }))
				.isInstanceOf(IllegalArgumentException.class);
	}

	/** 투명 배경 + 불투명 도트 + 반투명 가장자리 (후처리 결과와 같은 모양) */
	private static BufferedImage sample() {
		BufferedImage img = new BufferedImage(48, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 4; y < 28; y++) {
			for (int x = 8; x < 40; x++) {
				int alpha = (x == 8 || x == 39) ? 0x80 : 0xFF;
				img.setRGB(x, y, (alpha << 24) | ((x * 7) << 16) | ((y * 9) << 8) | 0x40);
			}
		}
		return img;
	}

	private static byte[] png(BufferedImage img) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "png", out);
		return out.toByteArray();
	}
}
