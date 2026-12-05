package com.wedding.guestbook.generation;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import com.luciad.imageio.webp.WebPWriteParam;

/**
 * 후처리 결과(PNG)를 무손실 WebP 로 바꾼다. 하객 화면은 정원의 모든 캐릭터 시트를 내려받아서 파일 크기가 곧 첫 로딩 시간이다.
 *
 * <p>무손실이라 도트 경계와 투명도가 그대로다 (손실 압축은 픽셀 그림의 경계에 얼룩이 생긴다).
 * Java 기본 ImageIO 는 WebP 를 못 써서 webp-imageio(libwebp 네이티브 포함)가 ImageIO 에 WebP 읽기·쓰기를 붙인다.
 */
public final class WebpEncoder {

	public static final String MIME_TYPE = "image/webp";

	private WebpEncoder() {
	}

	public static byte[] lossless(byte[] image) {
		try {
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(image));
			if (img == null) {
				throw new IllegalArgumentException("이미지가 아니다");
			}
			ImageWriter writer = ImageIO.getImageWritersByMIMEType(MIME_TYPE).next();
			WebPWriteParam param = new WebPWriteParam(writer.getLocale());
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionType(param.getCompressionTypes()[WebPWriteParam.LOSSLESS_COMPRESSION]);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
				writer.setOutput(stream);
				writer.write(null, new IIOImage(img, null, null), param);
			}
			finally {
				writer.dispose();
			}
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
