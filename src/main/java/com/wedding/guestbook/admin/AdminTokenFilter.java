package com.wedding.guestbook.admin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 관리자 API(/api/admin/**) 보호. 로그인 기능 대신, .env 의 ADMIN_TOKEN 과 같은 값을 X-Admin-Token 헤더로 보내야 통과한다.
 * 신랑·신부 두 사람만 쓰는 화면이라 계정 관리 없이 비밀 값 하나로 충분하다.
 *
 * <p>서버에 토큰이 설정되지 않았으면 관리자 API 를 전부 막는다. 설정을 빠뜨린 채 배포해도 열린 채로 남지 않게.
 */
public class AdminTokenFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Admin-Token";

	private final byte[] token;

	public AdminTokenFilter(String token) {
		this.token = token == null ? new byte[0] : token.strip().getBytes(StandardCharsets.UTF_8);
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		// CORS 사전 요청(OPTIONS)에는 헤더가 없다. 실제 요청에서 검사한다
		return !request.getRequestURI().startsWith("/api/admin/") || HttpMethod.OPTIONS.matches(request.getMethod());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (token.length == 0) {
			reject(response, HttpServletResponse.SC_FORBIDDEN, "ADMIN_DISABLED", "서버에 관리자 토큰이 설정되지 않았어요.");
			return;
		}
		String given = request.getHeader(HEADER);
		// 비교 시간이 입력과 상관없이 같도록 MessageDigest.isEqual (한 글자씩 맞춰 보는 공격 방지)
		if (given == null || !MessageDigest.isEqual(token, given.strip().getBytes(StandardCharsets.UTF_8))) {
			reject(response, HttpServletResponse.SC_UNAUTHORIZED, "ADMIN_UNAUTHORIZED", "관리자 토큰이 맞지 않아요.");
			return;
		}
		chain.doFilter(request, response);
	}

	private static void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
		response.setStatus(status);
		response.setContentType("application/json;charset=UTF-8");
		response.getWriter().write("{\"code\":\"%s\",\"message\":\"%s\"}".formatted(code, message));
	}
}
