package com.wedding.guestbook.generation.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.PhotoRejectedException;

/**
 * 실제 Gemini 를 부르지 않고(비용 0) 가짜 서버(MockRestServiceServer)로
 * "우리가 문서대로 요청을 보내는지"와 "응답에서 이미지를 제대로 꺼내는지"를 확인한다.
 */
class GeminiCandidateGeneratorTest {

	private static final String URL = "https://generativelanguage.googleapis.com/v1beta/interactions";
	private static final AppProperties.Gemini PROPS =
			new AppProperties.Gemini("test-key", "gemini-nano-banana-2.1", "2026-05-20", Duration.ofSeconds(5));
	private static final byte[] PHOTO = { 1, 2, 3 };

	private MockRestServiceServer server;
	private GeminiCandidateGenerator generator;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
		server = MockRestServiceServer.bindTo(builder).build();
		generator = new GeminiCandidateGenerator(builder.build(), PROPS);
	}

	@Test
	void 사진과_프롬프트를_보내고_응답_이미지를_꺼낸다() {
		String imageBase64 = Base64.getEncoder().encodeToString(new byte[] { 9, 9, 9 });
		server.expect(requestTo(URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("x-goog-api-key", "test-key"))
				.andExpect(header("Api-Revision", "2026-05-20"))
				.andExpect(jsonPath("$.model").value("gemini-nano-banana-2.1"))
				.andExpect(jsonPath("$.input[0].type").value("text"))
				.andExpect(jsonPath("$.input[1].type").value("image"))
				.andExpect(jsonPath("$.input[1].mime_type").value("image/jpeg"))
				.andExpect(jsonPath("$.input[1].data").value(Base64.getEncoder().encodeToString(PHOTO)))
				.andExpect(jsonPath("$.response_format.type").value("image"))
				.andRespond(withSuccess("""
						{ "id": "abc", "steps": [
						    { "type": "user_input" },
						    { "type": "model_output",
						      "content": [ { "type": "image", "mime_type": "image/png", "data": "%s" } ] } ] }
						""".formatted(imageBase64), MediaType.APPLICATION_JSON));

		byte[] candidate = generator.generateCandidate(PHOTO, "image/jpeg", 0);

		assertThat(candidate).containsExactly(9, 9, 9);
		server.verify();
	}

	@Test
	void 응답에_이미지가_없으면_사진_거절로_본다() {
		server.expect(requestTo(URL)).andRespond(withSuccess("""
				{ "steps": [ { "type": "model_output", "content": [ { "type": "text", "text": "I can't help with that." } ] } ] }
				""", MediaType.APPLICATION_JSON));

		// 같은 사진으로 다시 해도 결과가 같아서 재시도하면 돈만 든다 → 워커가 재시도하지 않게 전용 예외
		assertThatThrownBy(() -> generator.generateCandidate(PHOTO, "image/jpeg", 0))
				.isInstanceOf(PhotoRejectedException.class);
	}

	@Test
	void API_오류는_그대로_올려서_워커가_재시도하게_한다() {
		// 예: 크레딧 미충전, 요청 한도 초과
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

		assertThatThrownBy(() -> generator.generateCandidate(PHOTO, "image/jpeg", 0))
				.isInstanceOf(HttpClientErrorException.class)
				.isNotInstanceOf(PhotoRejectedException.class);
	}

	@Test
	void API_키가_없으면_서버_시작부터_막는다() {
		AppProperties.Gemini noKey = new AppProperties.Gemini("", "m", "r", Duration.ofSeconds(1));

		assertThatThrownBy(() -> new GeminiCandidateGenerator(RestClient.create(), noKey))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("GEMINI_API_KEY");
	}
}
