package com.wedding.guestbook.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.wedding.guestbook.config.AppProperties;

import jakarta.servlet.http.Cookie;

/**
 * 기기 ID: 쿠키가 기준이고, 쿠키만 지워진 경우 하객 화면이 localStorage 에 보관한 사본(X-Device-Id 헤더)으로 되살린다.
 * 같은 사람이 쿠키를 지우고 캐릭터를 또 만드는 것을 줄이기 위해서다.
 */
class DeviceIdFilterTest {

	private static final String COOKIE = "wg_device";

	private final DeviceIdFilter filter = filter();

	private static DeviceIdFilter filter() {
		AppProperties props = mock(AppProperties.class);
		when(props.device()).thenReturn(new AppProperties.Device(COOKIE, Duration.ofDays(365), false));
		return new DeviceIdFilter(props);
	}

	private record Result(String deviceId, MockHttpServletResponse response) {
		String issuedCookie() {
			return response.getHeader(HttpHeaders.SET_COOKIE);
		}
	}

	private Result call(String cookie, String header) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/characters/me");
		if (cookie != null) {
			request.setCookies(new Cookie(COOKIE, cookie));
		}
		if (header != null) {
			request.addHeader(DeviceIdFilter.HEADER, header);
		}
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return new Result((String) request.getAttribute(DeviceIdFilter.ATTRIBUTE), response);
	}

	@Test
	void 쿠키가_있으면_그_ID_를_쓰고_새로_발급하지_않는다() throws Exception {
		String id = UUID.randomUUID().toString();

		Result result = call(id, null);

		assertThat(result.deviceId()).isEqualTo(id);
		assertThat(result.issuedCookie()).isNull();
	}

	@Test
	void 쿠키가_없고_사본도_없으면_새_ID_를_발급한다() throws Exception {
		Result result = call(null, null);

		assertThat(result.deviceId()).isNotNull();
		assertThat(result.issuedCookie()).contains(COOKIE + "=" + result.deviceId()).contains("HttpOnly");
	}

	@Test
	void 쿠키만_지워졌으면_사본으로_같은_ID_를_되살리고_쿠키도_다시_준다() throws Exception {
		String saved = UUID.randomUUID().toString();

		Result result = call(null, saved);

		assertThat(result.deviceId()).isEqualTo(saved);
		assertThat(result.issuedCookie()).contains(COOKIE + "=" + saved);
	}

	@Test
	void 쿠키와_사본이_다르면_쿠키가_이긴다() throws Exception {
		String cookie = UUID.randomUUID().toString();

		Result result = call(cookie, UUID.randomUUID().toString());

		assertThat(result.deviceId()).isEqualTo(cookie);
	}

	@Test
	void 사본이_UUID_형식이_아니면_무시하고_새로_발급한다() throws Exception {
		Result result = call(null, "<script>");

		assertThat(result.deviceId()).isNotEqualTo("<script>");
		UUID.fromString(result.deviceId()); // 새로 만든 UUID
	}

	@Test
	void 응답에_기기_ID_를_실어_하객_화면이_사본을_저장하게_한다() throws Exception {
		String id = UUID.randomUUID().toString();

		assertThat(call(id, null).response().getHeader(DeviceIdFilter.HEADER)).isEqualTo(id);
	}
}
