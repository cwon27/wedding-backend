package com.wedding.guestbook.generation.gemini;

import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.CandidateGenerator;
import com.wedding.guestbook.generation.PhotoRejectedException;

/**
 * Gemini(Nano Banana) 로 하객 사진 → 정면 픽셀 캐릭터 후보 4장.
 *
 * <p>API: POST /v1beta/interactions — 텍스트 프롬프트와 사진을 input 배열로 보내면
 * 응답의 steps[].content[] 에 base64 이미지가 담겨 온다.
 *
 * <p>한 번 호출에 이미지 1장. 4장을 동시에 부르는 일은 CharacterGenerationProcessor 가 한다
 * (칸마다 따로 저장해야 일부 실패 때 성공한 장을 버리지 않는다).
 */
public class GeminiCandidateGenerator implements CandidateGenerator {

	/**
	 * 사진(IMAGE 1) + 몸통 템플릿(IMAGE 2: 좌우 반전한 신랑) + 그림체 참고(IMAGE 3: 신부) 를 같이 보낸다.
	 * "신랑의 몸에 사진 속 사람의 얼굴·머리·옷을 입힌다" — 그래서 하객마다 몸통, 자세, 크기, 도트 굵기가 신랑·신부와 같다.
	 * 신랑을 미리 좌우 반전해 보내는 이유: 하객은 신랑과 반대(화면 왼쪽)를 보고 서야 하는데, AI 에게 "뒤집어 그려" 라고 하면 자주 틀린다.
	 * 처음엔 특징 없는 회색 옷 템플릿을 보냈는데 결과가 그 템플릿처럼 밋밋하고 얼굴도 덜 닮아서 신랑·신부로 바꿨다.
	 * 표정은 사진을 따른다 (모두 같은 미소가 되지 않게). 글자·로고는 어디에도 그리지 않게 한다 (브랜드 글자가 남았었다).
	 * 배경은 마젠타(#FF00FF): 옷이나 머리색에 거의 안 쓰이는 색이라 후처리에서 배경만 지우기 쉽다.
	 */
	static final String PROMPT = """
			You will receive three images.
			IMAGE 1 is a photo of a real person. It is the ONLY source for who the character is.
			IMAGE 2 is the BODY TEMPLATE: a finished character from our game (a groom in a tuxedo).
			IMAGE 3 is a STYLE REFERENCE: another finished character from our game (a bride).

			TASK
			Create ONE chibi pixel-art game character of the person in IMAGE 1.
			Think of it as re-dressing the body of IMAGE 2: keep the body of IMAGE 2 exactly,
			then give it the face, hair and clothes of the person in IMAGE 1.

			KEEP FROM IMAGE 2 EXACTLY (body, pose, direction, size)
			- The same body: the same head size, head-to-body ratio, shoulder width, torso length,
			  arm length and thickness, leg length and thickness, and the same overall silhouette size.
			- The same pose and the same direction: standing, body turned slightly toward the LEFT side
			  of the image exactly like IMAGE 2, arms hanging down at the sides with hands visible,
			  legs and feet in the same positions. Do not mirror it, do not turn it to the front.
			- The same position and size on the canvas.
			- Do NOT keep anything else from IMAGE 2: no tuxedo, no white shirt, no bow tie,
			  no flower on the chest, not its face and not its hairstyle.

			MATCH THE ART STYLE OF IMAGE 2 AND IMAGE 3
			- Same pixel size: the pixel blocks and the dark outline must be just as coarse, thick and
			  clearly visible as in the references. Do not draw finer details, thinner lines or smoother
			  shading than the references. It must clearly read as pixel art, not as a smooth illustration.
			- Same face rendering: large eyes with highlights and dark upper lashes, defined eyebrows,
			  a small nose, light blush on the cheeks and a clearly drawn mouth.
			- Hair with several tones and highlights; clothes with several shading tones and folds;
			  the same soft cel shading and natural colors as the references.
			- From IMAGE 3 take ONLY the drawing style. No wedding dress, no veil, no tiara,
			  no bouquet, not its face and not its hairstyle.

			TAKE FROM IMAGE 1 (make it clearly recognizable as this person)
			- Facial expression exactly as in the photo (smiling, laughing, neutral, mouth open...).
			- Face shape, eye shape, eyebrows, glasses, facial hair, lip color.
			- Skin tone: fair, bright and clear like the skin in IMAGE 2 and IMAGE 3. Ignore shadows,
			  sunlight and colored light in the photo. Never make the skin darker than in the photo.
			- Hairstyle, hair length, bangs, hair color and how the hair falls.
			- The exact outfit: type, cut, sleeves, neckline, colors and patterns of every visible
			  piece of clothing, plus accessories (earrings, necklace, rings, hat, bag), fitted onto
			  the body of IMAGE 2.
			- NO LETTERS: never draw any letters, words, numbers, logos or brand marks anywhere on the
			  character. Replace printed text and logos on clothes and shoes with plain color.

			IF THE PHOTO IS NOT A STANDING FULL-BODY PHOTO
			- If the person is sitting, leaning, cropped or posing differently, still draw them in the
			  pose of IMAGE 2.
			- If only the face or upper body is visible, invent the missing parts so they naturally
			  match the visible outfit and the person's style.
			- If several people appear, draw only the most prominent person near the center.
			- Ignore anything that is not part of the person: phone screenshot icons, page numbers,
			  buttons, stickers, text overlays and the background.

			OUTPUT
			- Exactly one character, full body from the top of the hair to the bottom of the shoes,
			  nothing cropped, centered with empty margin on all sides.
			- Background: one plain solid magenta color #FF00FF covering the whole canvas.
			- No shadow, floor, frame, text, watermark or other objects.
			""";

	private final RestClient http;
	private final AppProperties.Gemini props;
	private final String bodyTemplateBase64;
	private final String styleReferenceBase64;

	/** 몸통 템플릿 (classpath): 정원 단상의 신랑 대기 그림 첫 칸을 좌우 반전, 마젠타 바탕 384px. 만드는 법은 tools/character-art/README.md */
	public static final String BODY_TEMPLATE = "generation/groom-body.png";
	/** 그림체 참고 (classpath): 신부 대기 그림 첫 칸, 마젠타 바탕 384px */
	public static final String STYLE_REFERENCE = "generation/bride-style.png";

	/**
	 * @param http 기본 주소(https://generativelanguage.googleapis.com)와 타임아웃이 설정된 클라이언트
	 */
	public GeminiCandidateGenerator(RestClient http, AppProperties.Gemini props, byte[] bodyTemplate, byte[] styleReference) {
		if (props.apiKey() == null || props.apiKey().isBlank()) {
			throw new IllegalStateException("app.generation.candidates=gemini 이면 GEMINI_API_KEY 가 필요합니다");
		}
		// 참고 그림 없이 돌면 그림체·몸통이 제멋대로인 후보에 돈만 쓴다 → 아예 시작하지 않는다
		requireImage(bodyTemplate, BODY_TEMPLATE);
		requireImage(styleReference, STYLE_REFERENCE);
		this.http = http;
		this.props = props;
		this.bodyTemplateBase64 = Base64.getEncoder().encodeToString(bodyTemplate);
		this.styleReferenceBase64 = Base64.getEncoder().encodeToString(styleReference);
	}

	private static void requireImage(byte[] image, String name) {
		if (image == null || image.length == 0) {
			throw new IllegalStateException("Gemini 후보 생성에는 참고 그림이 필요합니다: " + name);
		}
	}

	@Override
	public byte[] generateCandidate(byte[] photo, String photoMimeType, int slot) {
		return generateOne(Base64.getEncoder().encodeToString(photo), photoMimeType);
	}

	private byte[] generateOne(String photoBase64, String photoMimeType) {
		Map<String, Object> body = Map.of(
				"model", props.model(),
				"input", List.of(
						Map.of("type", "text", "text", PROMPT),
						Map.of("type", "image", "mime_type", photoMimeType, "data", photoBase64), // IMAGE 1
						Map.of("type", "image", "mime_type", "image/png", "data", bodyTemplateBase64), // IMAGE 2
						Map.of("type", "image", "mime_type", "image/png", "data", styleReferenceBase64)), // IMAGE 3
				"response_format", Map.of(
						"type", "image",
						"mime_type", "image/jpeg", // API 가 JPEG 만 받는다 (png 는 400). 얼룩은 후처리의 색 거리 허용치가 흡수한다
						"aspect_ratio", "1:1",
						"image_size", "1K"));

		InteractionResponse response = http.post()
				.uri("/v1beta/interactions")
				.header("x-goog-api-key", props.apiKey())
				.header("Api-Revision", props.apiRevision())
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(InteractionResponse.class);

		return Base64.getDecoder().decode(lastImage(response));
	}

	/** 응답에서 마지막 이미지 블록을 찾는다. 안전 정책 등으로 이미지가 없으면 사진 거절 예외 */
	private static String lastImage(InteractionResponse response) {
		String found = null;
		if (response != null && response.steps() != null) {
			for (InteractionResponse.Step step : response.steps()) {
				if (step.content() == null) {
					continue;
				}
				for (InteractionResponse.Content content : step.content()) {
					if ("image".equals(content.type()) && content.data() != null) {
						found = content.data();
					}
				}
			}
		}
		if (found == null) {
			// 오류 없이 글만 돌아오는 경우: 대부분 안전 정책 거절이라 같은 사진으로는 다시 해도 안 된다
			throw new PhotoRejectedException("Gemini 응답에 이미지가 없습니다 (안전 정책으로 거절됐을 수 있음)");
		}
		return found;
	}
}
