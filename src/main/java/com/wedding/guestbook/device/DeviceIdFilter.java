package com.wedding.guestbook.device;

import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.wedding.guestbook.config.AppProperties;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 로그인 없이 "기기"를 구분하기 위한 쿠키.
 * 쿠키가 없으면 새 기기 ID 를 발급하고, 요청 속성에 담아 컨트롤러가 꺼내 쓰게 한다.
 * 기기당 캐릭터 1개 제한은 이 ID 를 기준으로 서버에서 판단한다.
 *
 * 쿠키만 지워진 경우를 위한 사본: 응답 헤더 X-Device-Id 로 ID 를 알려 주면 하객 화면이 localStorage 에 보관하고,
 * 매 요청에 같은 헤더로 다시 보낸다. 쿠키가 없을 때만 그 사본으로 같은 ID 를 되살린다 (쿠키가 있으면 쿠키가 이긴다).
 * 쿠키 값도 원래 사용자가 마음대로 바꿀 수 있는 값이라, 헤더를 믿어도 새로 열리는 구멍은 없다.
 * 남의 ID 를 쓰려면 무작위 UUID(122비트)를 맞혀야 한다.
 */
@Component
@RequiredArgsConstructor
public class DeviceIdFilter extends OncePerRequestFilter {

	public static final String ATTRIBUTE = DeviceIdFilter.class.getName() + ".deviceId";

	/** 요청: localStorage 에 보관한 사본 / 응답: 지금 기기 ID (사본 저장용) */
	public static final String HEADER = "X-Device-Id";

	private final AppProperties props;

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith("/api/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		AppProperties.Device device = props.device();
		String deviceId = readCookie(request, device.cookieName())
				.filter(DeviceIdFilter::isValid)
				.orElseGet(() -> {
					// 쿠키가 없으면: 사본이 있으면 그 ID 로 되살리고, 없거나 형식이 틀리면 새로 만든다. 어느 쪽이든 쿠키를 다시 준다
					String issued = Optional.ofNullable(request.getHeader(HEADER))
							.filter(DeviceIdFilter::isValid)
							.orElseGet(() -> UUID.randomUUID().toString());
					ResponseCookie cookie = ResponseCookie.from(device.cookieName(), issued)
							.httpOnly(true)
							.secure(device.secure())
							.sameSite("Lax")
							.path("/")
							.maxAge(device.maxAge())
							.build();
					response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
					return issued;
				});
		request.setAttribute(ATTRIBUTE, deviceId);
		response.setHeader(HEADER, deviceId);
		chain.doFilter(request, response);
	}

	private static Optional<String> readCookie(HttpServletRequest request, String name) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return Optional.empty();
		}
		return Arrays.stream(cookies).filter(c -> name.equals(c.getName())).map(Cookie::getValue).findFirst();
	}

	private static boolean isValid(String value) {
		try {
			// UUID.fromString 은 "1-1-1-1-1" 같은 짧은 값도 받아 준다. 표준 36자 형태로 되돌렸을 때 같아야 진짜 UUID
			return UUID.fromString(value).toString().equalsIgnoreCase(value);
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}
}
