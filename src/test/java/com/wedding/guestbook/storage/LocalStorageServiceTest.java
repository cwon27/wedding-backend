package com.wedding.guestbook.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * /files 로 내려 주는 갤러리 사진의 캐시 규칙.
 * 웨딩 사진은 개인정보라 하객 폰(브라우저)에는 남기지 않고, Vercel CDN(서울)만 보관해 빠르게 한다.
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
		// 다시 만들기 때 같은 키(sprite.png, 후보 칸)에 덮어써서, 보관하면 예전 그림이 나온다
		assertThat(call("/files/characters/1/sprite.png").getHeader("Vercel-CDN-Cache-Control")).isNull();
	}
}
