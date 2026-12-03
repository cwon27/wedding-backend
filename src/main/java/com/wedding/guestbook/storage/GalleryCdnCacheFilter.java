package com.wedding.guestbook.storage;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 갤러리 사진(/files/gallery/**)을 Vercel CDN(서울)이 1년 보관하게 한다.
 * 운영에서는 하객 → Vercel 서울 → Railway 싱가포르를 매번 왕복해 530KB 사진 한 장이 1.7~3초 걸렸다.
 *
 * <p>Vercel-CDN-Cache-Control 은 Vercel 만 읽고 브라우저에는 넘기지 않는다. 브라우저용 Cache-Control 은 no-store
 * (LocalStorageService.GALLERY_BROWSER_CACHE) 라서 웨딩 사진이 하객 폰에 남지 않는다.
 * 사진마다 새 UUID 키라 같은 주소의 내용이 바뀌지 않아 오래 보관해도 안전하다 (지운 사진은 목록에서 빠져 주소를 아무도 모른다).
 * 캐릭터 파일은 다시 만들기 때 같은 키에 덮어써서 보관하지 않는다.
 */
@Component
public class GalleryCdnCacheFilter extends OncePerRequestFilter {

	static final String HEADER = "Vercel-CDN-Cache-Control";

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith("/files/gallery/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		response.setHeader(HEADER, "max-age=31536000");
		chain.doFilter(request, response);
	}
}
