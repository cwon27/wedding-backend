package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class FakeImageGeneratorTest {

	private final FakeImageGenerator generator = new FakeImageGenerator();
	private final ImagePostProcessor processor = new ImagePostProcessor();

	@Test
	void 후보는_한_장씩_64px_꼬마_비율() throws IOException {
		byte[] candidate = generator.generateCandidate(new byte[0], "image/jpeg", 0);

		BufferedImage first = ImageIO.read(new ByteArrayInputStream(candidate));
		assertThat(first.getWidth()).isEqualTo(64);
		assertThat(first.getHeight()).isEqualTo(64);
		// 비율 검사(headRatioOk)에 걸리면 개발 중에도 후보를 매번 두 번씩 만든다
		assertThat(ImagePostProcessor.headRatioOk(processor.headRatio(processor.candidate(candidate)))).isTrue();
	}

	@Test
	void 걷기는_AI_처럼_6포즈_한_장이라_같은_후처리로_12칸_시트가_된다() throws IOException {
		byte[] poses = generator.generateSpriteSheet(new byte[0]);
		BufferedImage raw = ImageIO.read(new ByteArrayInputStream(poses));
		assertThat(raw.getWidth() * 2).isEqualTo(raw.getHeight() * 3); // 3열 x 2행

		byte[] candidate = processor.candidate(generator.generateCandidate(new byte[0], "image/jpeg", 0));
		BufferedImage sheet = ImageIO.read(new ByteArrayInputStream(processor.spriteSheet(poses, candidate)));

		assertThat(sheet.getWidth()).isEqualTo(ImagePostProcessor.CHARACTER_SIZE * 4);
		assertThat(sheet.getHeight()).isEqualTo(ImagePostProcessor.CHARACTER_SIZE * 3);
	}
}
