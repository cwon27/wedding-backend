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
import com.wedding.guestbook.generation.AiUnavailableException;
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
	private static final byte[] BODY = { 7, 7 };
	private static final byte[] STYLE = { 8, 8 };

	private MockRestServiceServer server;
	private GeminiCandidateGenerator generator;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
		server = MockRestServiceServer.bindTo(builder).build();
		generator = new GeminiCandidateGenerator(builder.build(), PROPS, BODY, STYLE);
	}

	@Test
	void 사진_다음에_몸통_템플릿과_그림체_참고를_보낸다() {
		// 프롬프트가 "IMAGE 1 = 사람 사진, IMAGE 2 = 몸통(좌우 반전한 신랑), IMAGE 3 = 그림체(신부)" 로 부르므로 순서가 바뀌면 역할이 뒤집힌다
		server.expect(requestTo(URL))
				.andExpect(jsonPath("$.input.length()").value(4))
				.andExpect(jsonPath("$.input[1].data").value(Base64.getEncoder().encodeToString(PHOTO)))
				.andExpect(jsonPath("$.input[2].mime_type").value("image/png"))
				.andExpect(jsonPath("$.input[2].data").value(Base64.getEncoder().encodeToString(BODY)))
				.andExpect(jsonPath("$.input[3].mime_type").value("image/png"))
				.andExpect(jsonPath("$.input[3].data").value(Base64.getEncoder().encodeToString(STYLE)))
				.andRespond(withSuccess(IMAGE_RESPONSE, MediaType.APPLICATION_JSON));

		generator.generateCandidate(PHOTO, "image/jpeg", 0);

		server.verify();
	}

	@Test
	void 프롬프트는_얼굴_없는_몸통에_사진_속_사람을_입히고_꼬마_비율을_지키게_한다() {
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("IMAGE 1", "IMAGE 2", "IMAGE 3", "BODY TEMPLATE", "Facial expression", "NO LETTERS", "#FF00FF")
				// 몸통 템플릿에 얼굴이 있으면 남자 하객이 신랑 얼굴이 됐다 → 얼굴 없는 템플릿 + 얼굴은 사진에서만
				.contains("blank gray head", "THE MOST IMPORTANT RULE")
				// 전신 셀카를 보내면 머리가 작고 몸이 긴 캐릭터가 나왔다 → 비율을 숫자로 못 박는다
				.contains("CHIBI PROPORTIONS", "between 45% and 50%")
				// 사용자가 고른 후보처럼 굵은 도트: 매끈한 일러스트처럼 나온 후보가 있었다 → 목표 모습을 구체적으로
				.contains("THE TARGET LOOK", "one block thick", "2 or 3 flat shades")
				.doesNotContain("gentle smile", "groom in a tuxedo"); // 표정은 사진을 따른다 (모두 같은 미소가 되지 않게)
	}

	@Test
	void 프롬프트는_도트_느낌을_강하게_요청하고_부드러운_명암을_요청하지_않는다() {
		// v9: "도트 느낌이 약하다" — 블록을 굵게(키 48 → 40블록), 색 수 제한, 질감·디더링 금지
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("about 40 blocks tall", "at most about 24 colors", "no dithering")
				// v8 에는 "평면 2~3단" 과 "여러 톤·부드러운 셀 명암" 이 같이 있어 AI 가 부드러운 쪽으로 그렸다.
				// 블록 크기도 "48블록" 과 "폭의 1/64" 로 두 번 다르게 적혀 있었다
				.doesNotContain("soft cel shading", "several tones and highlights", "1/64", "about 48");
	}

	@Test
	void 참고_그림이_없으면_시작하지_않는다() {
		assertThatThrownBy(() -> new GeminiCandidateGenerator(RestClient.create(), PROPS, new byte[0], STYLE))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new GeminiCandidateGenerator(RestClient.create(), PROPS, BODY, null))
				.isInstanceOf(IllegalStateException.class);
	}

	private static final String IMAGE_RESPONSE = """
			{ "steps": [ { "type": "model_output", "content": [ { "type": "image", "mime_type": "image/png", "data": "CQkJ" } ] } ] }
			""";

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
				// 실제 API 는 결과 형식으로 image/jpeg 만 받는다 (image/png 은 400 invalid_request, 2026-12-04 실제 호출로 확인)
				.andExpect(jsonPath("$.response_format.mime_type").value("image/jpeg"))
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
	void 크레딧_소진이나_키_권한_문제는_다시_해도_소용없는_오류로_알린다() {
		// 2026-12-07 실제로 선불 크레딧이 떨어져 402 가 왔는데, 일시 오류로 보고 3번씩 재시도하고 하객의 다시 만들기 횟수를 깎았다
		for (HttpStatus status : new HttpStatus[] { HttpStatus.PAYMENT_REQUIRED, HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN }) {
			server.reset();
			server.expect(requestTo(URL)).andRespond(withStatus(status));

			assertThatThrownBy(() -> generator.generateCandidate(PHOTO, "image/jpeg", 0))
					.isInstanceOf(AiUnavailableException.class)
					.extracting("httpStatus").isEqualTo(status.value());
		}
	}

	@Test
	void API_키가_없으면_서버_시작부터_막는다() {
		AppProperties.Gemini noKey = new AppProperties.Gemini("", "m", "r", Duration.ofSeconds(1));

		assertThatThrownBy(() -> new GeminiCandidateGenerator(RestClient.create(), noKey, BODY, STYLE))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("GEMINI_API_KEY");
	}
}
