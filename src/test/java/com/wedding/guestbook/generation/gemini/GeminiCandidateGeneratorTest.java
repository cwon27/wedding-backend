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
				.contains("CHIBI PROPORTIONS")
				// 매끈한 일러스트처럼 나온 후보가 있었다 → 목표 모습을 구체적으로 (도트 굵기는 참고 그림을 따른다, v11)
				.contains("THE TARGET LOOK")
				.doesNotContain("gentle smile", "groom in a tuxedo"); // 표정은 사진을 따른다 (모두 같은 미소가 되지 않게)
	}

	@Test
	void 프롬프트는_도트를_굵게_요청하지_않는다() {
		// v11: v9 의 "키 약 40블록, 블록이 하나하나 보이게, 참고보다 가늘게 그리지 말 것" 때문에 블록이 아주 굵게 나왔다.
		// 신랑·신부는 일부러 도트를 약하게 고쳤으니 하객도 참고 그림(새 신랑·신부)의 잔 도트를 따르게 한다
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("same pixel size as IMAGE 2 and IMAGE 3")
				.doesNotContain("40 blocks", "big square pixel blocks", "never finer", "at least as coarse",
						"soft cel shading", "1/64", "about 48");
	}

	@Test
	void 프롬프트는_도트가_보이는_중간_굵기를_숫자로_요청한다() {
		// v12: v11 은 "잔 도트, 부드럽게, 투박하지 않게" 만 써서 도트가 아예 안 보이는 매끈한 그림이 나왔다.
		// v10 은 키 40블록이라 너무 굵었다. 신랑·신부 정도(키 약 64픽셀)로, 도트가 보이게
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("about 64 pixels tall", "clearly visible square pixels", "no visible pixels")
				.doesNotContain("clean and soft");
	}

	@Test
	void 프롬프트는_머리_크기를_새_신랑_비율에_맞춘다() {
		// v10: 새 신랑 그림을 재 보니 머리 폭이 키의 42%, 머리 높이(머리끝~턱)가 38%. 예전 지시(폭 45~50%)는 그보다 컸다.
		// v11: 몸통 템플릿도 새 신랑으로 바꿔 회색 머리가 바로 그 크기다 → "회색 머리보다 작게" 대신 "같은 크기로"
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("between 40% and 44%", "about 38% of the total height", "the same size as the gray head")
				.doesNotContain("between 45% and 50%", "too big");
	}

	@Test
	void 프롬프트는_외곽선을_검정색으로_그리게_한다() {
		// v10: 새 신랑·신부는 외곽선이 검정색이다. "dark outline" 이라고만 하면 갈색·남색 외곽선이 나온다
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("pure black outline", "#000000")
				.doesNotContain("dark outline");
	}

	@Test
	void 프롬프트는_신부_얼굴을_보여_주지_않고_얼굴_생김새는_사진에서만_가져온다() {
		// v13: 그림체 참고(신부)의 얼굴을 보고 하객들이 모두 신부 얼굴(눈 모양·볼터치·미소)로 나왔다 (2026-12-08, 4명).
		// 신랑 몸통 템플릿처럼 신부 얼굴도 회색으로 비우고, 얼굴 묘사 문장은 "그리는 방식만 같게, 생김새는 사진" 으로
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("with a blank gray face", "eyelids", "LIKENESS")
				.doesNotContain("drawn like IMAGE 3", "Same face rendering", "how eyes, lashes, blush");
	}

	@Test
	void 프롬프트는_얼굴을_예쁘게_그리는_공통_규칙과_닮는_요소를_나눠_적는다() {
		// v14: v13 은 닮게 하려고 "눈을 사진보다 크게 그리지 말 것, 귀여운 얼굴로 그리지 말 것" 을 넣었더니 작고 퀭한 눈의 못생긴 얼굴이 나왔다.
		// 꼬마 캐릭터의 예쁜 그리기(큰 눈, 속눈썹, 볼터치, 작은 코)는 모두 같게, 누구인지는 머리·눈썹·눈꼬리·얼굴형·안경·점으로
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("ATTRACTIVE", "soft pink blush", "best-looking version", "LIKENESS")
				.doesNotContain("eyes bigger or rounder than in the photo", "same cute face", "Blush only if");
	}

	@Test
	void 프롬프트는_눈_크기를_사진에_맞춰_달라지게_하고_피부는_밝되_사람마다_다르게_한다() {
		// v15: 눈을 모두 크게만 그리라고 하면 다 같은 왕눈이가 된다 → 범위 안에서 사진 속 눈 크기를 따른다.
		// 피부는 전체를 밝게 하되, 하얀 사람과 그을린 사람의 차이는 남긴다 (누구인지 보여 주는 특징)
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("between 15% and 22% of the face height", "smaller eyes in the photo", "Skin tone", "one step brighter")
				.doesNotContain("about a quarter", "Keep the eyes big", "big attractive eyes");
	}

	@Test
	void 프롬프트는_사진이_반대쪽을_봐도_얼굴과_발을_모두_왼쪽으로_그리게_한다() {
		assertThat(GeminiCandidateGenerator.PROMPT)
				.contains("even if the person in the photo faces the other way", "the nose and the shoes point to the same side");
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
