package com.wedding.guestbook.generation.gemini;

import java.util.List;

import org.springframework.web.client.RestClient;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.CandidateGenerator;
import com.wedding.guestbook.generation.PhotoRejectedException;

/**
 * Gemini(Nano Banana) 로 하객 사진 → 픽셀 캐릭터 후보 1장 (처리기가 칸마다 불러 4장).
 * 한 장씩 부르는 이유: 칸마다 따로 저장해야 일부 실패 때 성공한 장을 버리지 않는다 (CharacterGenerationProcessor).
 */
public class GeminiCandidateGenerator implements CandidateGenerator {

	/**
	 * 사진(IMAGE 1) + 몸통 템플릿(IMAGE 2: 얼굴 없는 회색 머리의 몸) + 그림체 참고(IMAGE 3: 신부) 를 같이 보낸다.
	 * "이 몸에 사진 속 사람의 얼굴·머리·옷을 입힌다" — 그래서 하객마다 몸통, 자세, 크기, 도트 굵기가 같다.
	 *
	 * <ul>
	 * <li>템플릿에 얼굴이 있으면(예전: 좌우 반전한 신랑) 남자 하객이 신랑 얼굴로 나왔다 → 머리를 회색으로 비우고,
	 *     얼굴은 사진에서만 가져오라는 규칙을 맨 앞에 둔다.
	 * <li>전신 셀카를 보내면 사진 속 실제 비율(작은 머리, 긴 다리)을 따라갔고, 머리가 너무 크게 나온 적도 있다
	 *     → "머리 폭 = 키의 45~50%, 머리 높이 = 키의 40%" 를 숫자로 적는다. 그래도 가끔 안 따라서 처리기가 머리 비율을 재고
	 *     범위(0.44~0.52)를 벗어나면 한 번 다시 만든다 (ImagePostProcessor.headRatioOk).
	 * <li>매끈한 일러스트처럼 나온 후보가 있었다 → "THE TARGET LOOK" 에 사용자가 고른 후보의 모습을 구체적으로 적는다:
	 *     키 약 48 블록, 한 블록 두께 외곽선, 재질마다 2~3 단색, 계단 모양 가장자리, 틀린 예.
	 *     (하객이 고를 수 없게 1장만 만들게 바꾼 뒤라 매번 같은 모습이 나와야 한다.) 사진 4장 x 2번 실제 호출로 확인.
	 * <li>표정은 사진을 따른다 (모두 같은 미소가 되지 않게). 글자·로고는 어디에도 그리지 않는다 (브랜드 글자가 남았었다).
	 * <li>배경은 마젠타(#FF00FF): 옷이나 머리색에 거의 안 쓰이는 색이라 후처리에서 배경만 지우기 쉽다.
	 * </ul>
	 */
	static final String PROMPT = """
			You will receive three images.
			IMAGE 1 is a photo of a real person. It is the ONLY source for who the character is.
			IMAGE 2 is the BODY TEMPLATE: a body from our game with a blank gray head (no face, no hair).
			IMAGE 3 is a STYLE REFERENCE: another finished character from our game (a bride).

			THE MOST IMPORTANT RULE
			The face and the hair must come ONLY from the person in IMAGE 1 (the photo).
			IMAGE 2 has no face on purpose. Never invent a face from IMAGE 2 or IMAGE 3, and never make
			the character look like a groom or a bride. If the result looks like a different person than
			the photo, it is wrong.

			THE TARGET LOOK (check the result against this list before you answer)
			- A classic 16-bit RPG game sprite that was drawn small and scaled up: the whole character is
			  built from big square pixel blocks. From the top of the hair to the soles it is about 40 blocks tall
			  and about 20 blocks wide, so every single block is clearly visible as a square.
			- Every block is one solid color. Every edge and curve is a clean stair-step of whole blocks.
			  No smooth curves, no thin lines, no lines thinner than one block, no anti-aliasing, no blur,
			  no texture, no noise, no dithering, no gradients inside a block.
			- A small limited palette like an old game console: the whole character uses at most about 24 colors.
			- A continuous dark outline exactly one block thick around the whole character, the same as
			  in IMAGE 2 and IMAGE 3.
			- Flat colors: each material (skin, hair, each piece of clothing) uses only 2 or 3 flat shades
			  with hard stair-step edges between them. No gradients, no airbrush, no soft painted shading.
			- Eyes, eyebrows, mouth and blush are drawn with only a few blocks each, like IMAGE 3.
			- It is WRONG if the result looks like a smooth anime illustration, a vector drawing or a 3D
			  render, if the details are finer than the references, if the head is small on a long body,
			  or if the head is oversized.

			TASK
			Create ONE chibi pixel-art game character of the person in IMAGE 1.
			Think of it as re-dressing the body of IMAGE 2: keep the body of IMAGE 2 exactly,
			then give it the face, hair and clothes of the person in IMAGE 1.

			CHIBI PROPORTIONS (always, whatever the photo looks like)
			- Use the body proportions of IMAGE 2, never the real proportions of the photo. Even if the
			  person in the photo is tall and slim with long legs, the character is a short chibi.
			- The head is big but not oversized: the head with hair is between 45% and 50% of the total
			  character height wide (never less, never more), and from the top of the hair to the chin it
			  is about 40% of the total height. The total height is only about 2 and a half heads.
			- Short torso and short legs exactly like IMAGE 2. Never draw a small head on a long body,
			  and never draw a giant head on a tiny body.
			- The head of IMAGE 2 shows exactly the right head size. Keep the new head (hair included)
			  the same size as that gray head: hair volume must not make it much bigger.

			KEEP FROM IMAGE 2 EXACTLY (body, pose, direction, size)
			- The same body: the same head size, head-to-body ratio, shoulder width, torso length,
			  arm length and thickness, leg length and thickness, and the same overall silhouette size.
			- The same pose and the same direction: standing, body turned slightly toward the LEFT side
			  of the image exactly like IMAGE 2, arms hanging down at the sides with hands visible,
			  legs and feet in the same positions. Do not mirror it, do not turn it to the front.
			- The same position and size on the canvas.
			- The gray head of IMAGE 2 only shows the head size and position. Draw the real head, face
			  and hair of the person in IMAGE 1 there.
			- Do NOT keep anything else from IMAGE 2: no tuxedo, no white shirt, no bow tie,
			  no flower on the chest.

			MATCH THE ART STYLE OF IMAGE 2 AND IMAGE 3
			- Same pixel size: the whole character is drawn with big square pixel blocks of the size given in
			  THE TARGET LOOK. The pixel blocks and the dark outline must be at least as coarse, thick and
			  clearly visible as in the references, never finer. Do not draw finer details, thinner lines or
			  smoother shading than the references. It must clearly read as pixel art, not as a smooth illustration.
			- Same face rendering, built from blocks: large eyes with a one-block highlight and dark upper
			  lashes, defined eyebrows, a small nose, light blush on the cheeks and a clearly drawn mouth.
			- Hair: 2 or 3 flat tones plus a highlight made of whole blocks. Clothes: 2 or 3 flat shades with
			  stair-step folds. Natural colors like the references, but always flat blocks, never smooth shading.
			- From IMAGE 3 take ONLY the drawing technique (how eyes, lashes, blush and shading are
			  drawn). Never copy its face shape, eyes, hairstyle, wedding dress, veil, tiara or bouquet.

			TAKE FROM IMAGE 1 (make it clearly recognizable as this person)
			- Facial expression exactly as in the photo (smiling, laughing, neutral, mouth open...).
			- Face shape, eye shape and size, eyebrows, nose, glasses, facial hair, lip color - drawn so
			  that someone who knows this person would recognize them.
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

	/** 몸통 템플릿 (classpath): 신랑 대기 그림 첫 칸을 좌우 반전하고 머리를 회색으로 비운 것, 마젠타 바탕 384px. 만드는 법은 tools/character-art/README.md */
	public static final String BODY_TEMPLATE = "generation/body-template.png";
	/** 그림체 참고 (classpath): 신부 대기 그림 첫 칸, 마젠타 바탕 384px */
	public static final String STYLE_REFERENCE = "generation/bride-style.png";

	private final GeminiClient gemini;
	private final byte[] bodyTemplate;
	private final byte[] styleReference;

	/** @param http 기본 주소(https://generativelanguage.googleapis.com)와 타임아웃이 설정된 클라이언트 */
	public GeminiCandidateGenerator(RestClient http, AppProperties.Gemini props, byte[] bodyTemplate, byte[] styleReference) {
		this.gemini = new GeminiClient(http, props);
		// 참고 그림 없이 돌면 그림체·몸통이 제멋대로인 후보에 돈만 쓴다 → 아예 시작하지 않는다
		this.bodyTemplate = requireImage(bodyTemplate, BODY_TEMPLATE);
		this.styleReference = requireImage(styleReference, STYLE_REFERENCE);
	}

	static byte[] requireImage(byte[] image, String name) {
		if (image == null || image.length == 0) {
			throw new IllegalStateException("Gemini 생성에 필요한 참고 그림이 없습니다: " + name);
		}
		return image;
	}

	@Override
	public byte[] generateCandidate(byte[] photo, String photoMimeType, int slot) {
		return gemini.generateImage(PROMPT, List.of(
						new GeminiClient.Image(photoMimeType, photo), // IMAGE 1
						new GeminiClient.Image("image/png", bodyTemplate), // IMAGE 2
						new GeminiClient.Image("image/png", styleReference)), // IMAGE 3
						"1:1", "1K")
				// 오류 없이 글만 돌아오는 경우: 대부분 안전 정책 거절이라 같은 사진으로는 다시 해도 안 된다 → 워커가 재시도하지 않게
				.orElseThrow(() -> new PhotoRejectedException("Gemini 응답에 이미지가 없습니다 (안전 정책으로 거절됐을 수 있음)"));
	}
}
