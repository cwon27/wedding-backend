package com.wedding.guestbook.admin;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** 관리자 API 는 .env 의 ADMIN_TOKEN 과 같은 X-Admin-Token 헤더가 있어야 통과한다 */
class AdminTokenFilterTest {

	private MockHttpServletResponse call(String configured, String path, String header) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
		if (header != null) {
			request.addHeader(AdminTokenFilter.HEADER, header);
		}
		MockHttpServletResponse response = new MockHttpServletResponse();
		new AdminTokenFilter(configured).doFilter(request, response, new MockFilterChain());
		return response;
	}

	@Test
	void 토큰이_맞으면_통과한다() throws Exception {
		assertThat(call("secret-token", "/api/admin/status", "secret-token").getStatus()).isEqualTo(200);
	}

	@Test
	void 토큰이_없거나_틀리면_401() throws Exception {
		assertThat(call("secret-token", "/api/admin/status", null).getStatus()).isEqualTo(401);
		assertThat(call("secret-token", "/api/admin/status", "wrong").getStatus()).isEqualTo(401);
	}

	@Test
	void 서버에_토큰이_설정되지_않았으면_관리자_API_를_모두_막는다() throws Exception {
		// 설정을 빠뜨린 채 배포해도 관리자 API 가 열린 채로 남지 않게
		assertThat(call("", "/api/admin/status", "").getStatus()).isEqualTo(403);
	}

	@Test
	void 관리자_API_가_아니면_검사하지_않는다() throws Exception {
		assertThat(call("secret-token", "/api/gallery", null).getStatus()).isEqualTo(200);
	}
}
