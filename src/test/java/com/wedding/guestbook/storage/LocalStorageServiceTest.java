package com.wedding.guestbook.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * /files 로 내려 주는 갤러리 사진의 캐시 규칙.
 * 웨딩 사진은 개인정보라 하객 폰(브라우저)에는 남기지 않고, Vercel CDN(서울)만 보관해 빠르게 한다.
 * 비공개 파일(원본 사진, "private/" 로 시작)은 /files 로 내려주지 않는다.
 */
class LocalStorageServiceTest {

	private MockHttpServletResponse call(String path) throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();
		new GalleryCdnCacheFilter().doFilter(new MockHttpServletRequest("GET", path), response, new MockFilterChain());
		return response;
	}

	@Test
	void 하객_브라우저에는_갤러리_사진을_저장하지_않는다() {
		assertThat(LocalStorageService.GALLERY_BROWSER_CACHE.getHeaderValue()).isEqualTo("no-store");
	}

	@Test
	void 갤러리_사진은_Vercel_CDN_만_1년_보관한다() throws Exception {
		// 사진마다 새 UUID 키라 같은 주소의 내용이 바뀌지 않는다. Vercel-CDN-Cache-Control 은 Vercel 만 읽고 브라우저에는 가지 않는다
		assertThat(call("/files/gallery/abc.jpg").getHeader("Vercel-CDN-Cache-Control")).isEqualTo("max-age=31536000");
	}

	@Test
	void 캐릭터_파일은_CDN_에도_보관하지_않는다() throws Exception {
		// 로컬 저장소는 개발용이라 캐릭터 파일까지 CDN 규칙을 늘리지 않는다 (운영 캐릭터 그림은 R2 공개 버킷에서 오래 캐시)
		assertThat(call("/files/characters/1/sprite.png").getHeader("Vercel-CDN-Cache-Control")).isNull();
	}

	@Test
	void 비공개_키는_파일_주소로_내려주지_않는다() {
		// 캐릭터 id 는 정원 목록에 그대로 나가서, 내려주면 남의 원본 사진 주소를 만들 수 있다
		assertThat(LocalStorageService.servable("private/characters/x/photo.jpg")).isFalse();
		assertThat(LocalStorageService.servable("/private/characters/x/photo.jpg")).isFalse();
		assertThat(LocalStorageService.servable("characters/x/sprite-ab12.webp")).isTrue();
		assertThat(LocalStorageService.servable("gallery/abc.jpg")).isTrue();
	}

	@Test
	void 비공개_파일에는_공개_주소를_만들지_않는다() {
		assertThatThrownBy(() -> new LocalStorageService().publicUrl("private/characters/x/photo.jpg"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(new LocalStorageService().publicUrl("gallery/abc.jpg")).isEqualTo("/files/gallery/abc.jpg");
	}
}
