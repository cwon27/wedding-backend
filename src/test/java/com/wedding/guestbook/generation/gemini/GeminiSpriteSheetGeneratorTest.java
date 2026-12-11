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
	void 프롬프트는_모든_칸에서_머리와_몸을_같은_방향으로_돌리게_한다() {
		// 실제 걷기 시트(2026-12-08): 머리는 6칸 모두 같은 쪽인데 몸통(지퍼·소매 줄무늬·어깨)만 칸마다 반대로 돌아갔다.
		// 칸을 통째로 뒤집으면 머리도 같이 뒤집혀서 후처리로는 못 고친다 → AI 가 처음부터 한 방향으로 그리게
		assertThat(GeminiSpriteSheetGenerator.PROMPT)
				.contains("ONE DIRECTION", "the head and the body always turn the same way",
						"stay on the same side in all six cells");
	}

	@Test
	void 프롬프트는_도트_굵기를_캐릭터_그대로_따르고_굵게_요청하지_않는다() {
		// 하객 후보를 잔 도트로 바꿨다(후보 프롬프트 v11). "큰 블록, 굵은 외곽선" 이라고 쓰면 걷기만 투박해질 수 있다
		assertThat(GeminiSpriteSheetGenerator.PROMPT)
				.contains("the same pixel size and the same black outline as IMAGE 1")
				.doesNotContain("big square pixel blocks", "thick dark");
	}

	@Test
	void 프롬프트는_상체를_고정하고_다리만_움직이게_한다() {
		// 운영 하객 11명: 걸을 때 칸이 바뀔 때마다 상체 그림의 절반이 달라져 어수선했다 (2026-12-11 사용자)
		assertThat(GeminiSpriteSheetGenerator.PROMPT)
				.contains("THE UPPER BODY IS FROZEN", "Only the legs and feet move", "arms do not swing")
				.doesNotContain("Only the legs, feet and arms move", "foot and arm positions");
	}

	@Test
	void 프롬프트는_치마를_바지로_바꾸지_않게_한다() {
		// 긴 원피스를 입은 하객이 걷는 칸에서 바지처럼 다리가 갈라졌다. 템플릿의 바지는 다리 위치만 알려 주는 것이다
		assertThat(GeminiSpriteSheetGenerator.PROMPT)
				.contains("SKIRTS AND DRESSES", "Never turn a skirt into trousers", "one single piece of cloth");
	}

	@Test
	void 포즈_템플릿의_상체는_여섯_칸이_모두_같다() throws Exception {
		// AI 는 글보다 같이 보낸 그림을 따른다: 템플릿의 팔·몸통이 칸마다 다르면 글로 고정하라고 해도 흔들린다
		var sheet = javax.imageio.ImageIO.read(getClass().getResourceAsStream("/" + GeminiSpriteSheetGenerator.POSE_TEMPLATE));
		for (int cell = 1; cell < 6; cell++) {
			for (int y = 0; y < 230; y++) {
				for (int x = 0; x < 320; x++) {
					assertThat(sheet.getRGB(cell % 3 * 320 + x, cell / 3 * 320 + y)).isEqualTo(sheet.getRGB(x, y));
				}
			}
		}
	}

	@Test
	void 포즈_템플릿이_없으면_시작하지_않는다() {
		assertThatThrownBy(() -> new GeminiSpriteSheetGenerator(new GeminiClient(RestClient.create(), PROPS), new byte[0]))
				.isInstanceOf(IllegalStateException.class);
	}
}
