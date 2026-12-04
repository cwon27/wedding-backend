package com.wedding.guestbook.generation.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.PhotoRejectedException;

/** 걷기 포즈 생성기가 문서대로 요청하고 응답을 해석하는지 가짜 서버로 확인한다 (비용 0) */
class GeminiSpriteSheetGeneratorTest {

	private static final String URL = "https://generativelanguage.googleapis.com/v1beta/interactions";
	private static final AppProperties.Gemini PROPS =
			new AppProperties.Gemini("test-key", "gemini-nano-banana-2.1", "2026-05-20", Duration.ofSeconds(5));
	/** 후보 원본: Gemini 가 준 JPEG (앞 3바이트가 JPEG 표시) */
	private static final byte[] JPEG_CHARACTER = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1 };
	/** 원본이 없는 예전 캐릭터: 192px PNG 후보 */
	private static final byte[] PNG_CHARACTER = { (byte) 0x89, 'P', 'N', 'G', 2 };
	private static final byte[] POSES = { 5, 5 };
	private static final String IMAGE_RESPONSE = """
			{ "steps": [ { "type": "model_output", "content": [ { "type": "image", "mime_type": "image/jpeg", "data": "CQkJ" } ] } ] }
			""";

	private MockRestServiceServer server;
	private GeminiSpriteSheetGenerator generator;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
		server = MockRestServiceServer.bindTo(builder).build();
		generator = new GeminiSpriteSheetGenerator(new GeminiClient(builder.build(), PROPS), POSES);
	}

	@Test
	void 캐릭터_다음에_포즈_템플릿을_보내고_6포즈_한_장을_2K_로_받는다() {
		server.expect(requestTo(URL))
				.andExpect(jsonPath("$.input.length()").value(3))
				.andExpect(jsonPath("$.input[0].type").value("text"))
				.andExpect(jsonPath("$.input[1].mime_type").value("image/jpeg")) // 파일 앞부분으로 형식을 알아낸다
				.andExpect(jsonPath("$.input[1].data").value(Base64.getEncoder().encodeToString(JPEG_CHARACTER)))
				.andExpect(jsonPath("$.input[2].mime_type").value("image/png"))
				.andExpect(jsonPath("$.input[2].data").value(Base64.getEncoder().encodeToString(POSES)))
				// 3열 x 2행이라 3:2. 1K 는 한 칸이 370px 남짓이라 줄이면 도트가 흐려서 2K
				.andExpect(jsonPath("$.response_format.aspect_ratio").value("3:2"))
				.andExpect(jsonPath("$.response_format.image_size").value("2K"))
				.andExpect(jsonPath("$.response_format.mime_type").value("image/jpeg"))
				.andRespond(withSuccess(IMAGE_RESPONSE, MediaType.APPLICATION_JSON));

		byte[] poses = generator.generateSpriteSheet(JPEG_CHARACTER);

		assertThat(poses).containsExactly(9, 9, 9);
		server.verify();
	}

	@Test
	void 원본이_없는_예전_캐릭터는_PNG_후보를_보낸다() {
		server.expect(requestTo(URL))
				.andExpect(jsonPath("$.input[1].mime_type").value("image/png"))
				.andRespond(withSuccess(IMAGE_RESPONSE, MediaType.APPLICATION_JSON));

		generator.generateSpriteSheet(PNG_CHARACTER);

		server.verify();
	}

	@Test
	void 응답에_이미지가_없으면_재시도할_수_있는_오류() {
		// 후보 단계와 달리 사진이 아니라 우리가 만든 캐릭터를 보낸다 → 거절이 아니라 일시적 실패로 보고 워커가 다시 시도
		server.expect(requestTo(URL)).andRespond(withSuccess("""
				{ "steps": [ { "type": "model_output", "content": [ { "type": "text", "text": "sorry" } ] } ] }
				""", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> generator.generateSpriteSheet(JPEG_CHARACTER))
				.isInstanceOf(IllegalStateException.class)
				.isNotInstanceOf(PhotoRejectedException.class);
	}

	@Test
	void 프롬프트는_첫_칸을_정지_그림으로_상체_크기와_도트를_그대로_한_방향으로() {
		assertThat(GeminiSpriteSheetGenerator.PROMPT)
				.contains("POSE TEMPLATE", "3-column by 2-row", "Cell 1", "UPPER BODY", "PIXEL ART", "LEFT", "#FF00FF");
	}

	@Test
	void 포즈_템플릿이_없으면_시작하지_않는다() {
		assertThatThrownBy(() -> new GeminiSpriteSheetGenerator(new GeminiClient(RestClient.create(), PROPS), new byte[0]))
				.isInstanceOf(IllegalStateException.class);
	}
}
