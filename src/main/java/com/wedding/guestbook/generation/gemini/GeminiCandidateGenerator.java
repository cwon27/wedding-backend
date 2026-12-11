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
	 *     → 머리 크기를 숫자로 적는다. 지금(v10)은 새 신랑 그림을 잰 "머리 폭 = 키의 40~44%, 머리 높이 = 키의 38%" 이고,
	 *     몸통 템플릿도 새 신랑으로 만들어(v11) 회색 머리가 바로 그 크기다. 그래도 가끔 안 따라서 처리기가 머리 비율을 재고
	 *     범위(0.40~0.46)를 벗어나면 한 번 다시 만든다 (ImagePostProcessor.headRatioOk).
	 * <li>외곽선은 신랑·신부처럼 순수 검정(#000000)으로 (v10). "dark outline" 만으로는 갈색·남색 외곽선이 나온다.
	 * <li>도트 굵기는 참고 그림(새 신랑·신부)을 따른다 (v11). v9 에서 "키 약 40블록, 참고보다 가늘게 그리지 말 것" 을 넣었더니
	 *     블록이 아주 굵게 나왔는데, 신랑·신부는 일부러 도트를 약하게 고친 그림이라 하객만 투박해 보였다.
	 * <li>신부 얼굴 비우기 (v13): 그림체 참고(신부)의 얼굴을 보고 하객 4명이 모두 신부 얼굴(눈 모양·볼터치·미소)로 나왔다.
	 *     신랑 몸통처럼 신부 얼굴도 회색으로 비우고, 얼굴 묘사는 "눈 하이라이트·외곽선 같은 그리는 방식만 같게, 생김새(눈 모양·크기·쌍꺼풀·눈썹·코·입·턱)는 사진" 으로.
	 * <li>예쁘게 + 닮게 (v14): v13 은 닮게 하려고 "눈을 사진보다 크게 그리지 말 것, 같은 귀여운 얼굴 금지, 볼터치는 사진에 있을 때만" 을
	 *     넣었더니 작은 도트 얼굴에서 눈이 작고 퀭한 못생긴 얼굴이 됐다. 얼굴 규칙을 둘로 나눈다: 예쁘게 그리는 법(큰 눈·속눈썹·볼터치·작은 코)은
	 *     모두 같게, 누구인지는 머리모양·눈썹·눈꼬리·쌍꺼풀·얼굴형·안경·점으로.
	 * <li>눈 크기와 피부색도 사람마다 (v15): 눈을 모두 크게만 그리면 다 같은 왕눈이가 되므로, 얼굴 높이의 15~22% 안에서 사진 속 눈 크기를 따른다.
	 *     피부는 모두 사진보다 한 단계 밝게 하되, 하얀 사람과 그을린 사람의 차이는 남긴다.
	 * <li>도트 굵기를 숫자로 (v12): v11 은 "잔 도트, 부드럽게" 만 써서 도트가 아예 안 보이는 매끈한 그림이 나왔다.
	 *     신랑·신부 정도(키 약 64픽셀, v9 의 40블록보다 잘게)로, "도트가 보이게" 와 "매끈하면 틀림" 을 같이 적는다.
	 * <li>매끈한 일러스트처럼 나온 후보가 있었다 → "THE TARGET LOOK" 에 사용자가 고른 후보의 모습을 구체적으로 적는다:
	 *     재질마다 2~3 단색, 틀린 예 (블록 수·외곽선 두께는 v11 에서 빼고 참고 그림을 따르게 했다).
	 *     (하객이 고를 수 없게 1장만 만들게 바꾼 뒤라 매번 같은 모습이 나와야 한다.) 사진 4장 x 2번 실제 호출로 확인.
	 * <li>표정은 사진을 따른다 (모두 같은 미소가 되지 않게). 글자·로고는 어디에도 그리지 않는다 (브랜드 글자가 남았었다).
	 * <li>배경은 마젠타(#FF00FF): 옷이나 머리색에 거의 안 쓰이는 색이라 후처리에서 배경만 지우기 쉽다.
	 * </ul>
	 */
	static final String PROMPT = """
			You will receive three images.
			IMAGE 1 is a photo of a real person. It is the ONLY source for who the character is.
			IMAGE 2 is the BODY TEMPLATE: a body from our game with a blank gray head (no face, no hair).
			IMAGE 3 is a STYLE REFERENCE: another finished character from our game (a bride) with a blank gray face.

			THE MOST IMPORTANT RULE
			The face and the hair must come ONLY from the person in IMAGE 1 (the photo).
			IMAGE 2 and IMAGE 3 have no face on purpose. Never invent a face from IMAGE 2 or IMAGE 3, and never make
			the character look like a groom or a bride. If the result looks like a different person than
			the photo, it is wrong.

			THE TARGET LOOK (check the result against this list before you answer)
			- A pixel-art game sprite with clearly visible square pixels, the same pixel size as IMAGE 2 and IMAGE 3:
			  from the top of the hair to the soles the character is about 64 pixels tall. Medium pixels: not
			  chunky like an old 8-bit sprite, and not smooth like an illustration.
			- Every edge and curve is a small stair-step of pixels, so the pixels can be seen on the face,
			  hair and clothes. No anti-aliased smooth curves, no blur, no texture, no noise, no dithering.
			- A continuous pure black outline (#000000) around the whole character, as thin as in IMAGE 2 and IMAGE 3.
			  Also outline the face, hair, arms, hands and each piece of clothing in the same pure black.
			  Never use a brown, gray, navy or colored outline, and never a lighter or broken outline.
			- Simple shading: each material (skin, hair, each piece of clothing) uses 2 or 3 shades like
			  IMAGE 2 and IMAGE 3. No airbrush, no painted gradients.
			- A lovely, ATTRACTIVE face (see THE FACE below).
			- It is WRONG if the result looks like a smooth anime illustration, a vector drawing or a 3D
			  render with no visible pixels, if the pixels are bigger and blockier than the references,
			  if the head is small on a long body, if the head is oversized, or if the face looks plain,
			  tired, stern, old or realistic with tiny eyes.

			TASK
			Create ONE chibi pixel-art game character of the person in IMAGE 1.
			Think of it as re-dressing the body of IMAGE 2: keep the body of IMAGE 2 exactly,
			then give it the face, hair and clothes of the person in IMAGE 1.

			CHIBI PROPORTIONS (always, whatever the photo looks like)
			- Use the body proportions of IMAGE 2, never the real proportions of the photo. Even if the
			  person in the photo is tall and slim with long legs, the character is a short chibi.
			- The head is big but not oversized: the head with hair is between 40% and 44% of the total
			  character height wide (never less, never more), and from the top of the hair to the chin it
			  is about 38% of the total height. The total height is about 2.6 heads.
			- Short torso and short legs exactly like IMAGE 2. Never draw a small head on a long body,
			  and never draw a giant head on a tiny body.
			- The gray head of IMAGE 2 shows exactly the right head size. Keep the new head (hair included)
			  the same size as the gray head: hair volume must not make it bigger.

			KEEP FROM IMAGE 2 EXACTLY (body, pose, direction, size)
			- The same body: the same head size, shoulder width, torso length,
			  arm length and thickness, leg length and thickness, and the same overall silhouette size.
			- The same pose and the same direction: standing, body turned slightly toward the LEFT side
			  of the image exactly like IMAGE 2, arms hanging down at the sides with hands visible,
			  legs and feet in the same positions. Do not mirror it, do not turn it to the front.
			- Turn the face, chest, legs and shoes all to the LEFT, even if the person in the photo faces the other way:
			  the nose and the shoes point to the same side. Never draw the face turned right above feet that point left.
			- The same position and size on the canvas.
			- The gray head of IMAGE 2 only shows the head size and position. Draw the real head, face
			  and hair of the person in IMAGE 1 there.
			- Do NOT keep anything else from IMAGE 2: no tuxedo, no white shirt, no bow tie,
			  no flower on the chest.

			MATCH THE ART STYLE OF IMAGE 2 AND IMAGE 3
			- Same pixel size and the same black outline as the references, neither bigger nor finer.
			  It must read as pixel art, not as a smooth illustration.
			- Hair: 2 or 3 tones plus a highlight. Clothes: 2 or 3 shades with simple folds.
			  Natural colors like the references.
			- From IMAGE 3 take ONLY the drawing technique (pixel size, outline, how hair and clothes are
			  shaded). Never copy its hairstyle, wedding dress, veil, tiara or bouquet.

			THE FACE (two parts, both are required)
			1) ATTRACTIVE - every character of our game is drawn this way, men and women:
			- The best-looking version of this person: pretty or handsome, fresh, young and friendly, like a
			  beloved game character. These are wedding guests who will be happy to see themselves.
			- Clear, lively eyes with a dark iris, a small white highlight and a clean dark upper lash line.
			  The height of each eye is between 15% and 22% of the face height (hair not counted): never tiny dots,
			  and never huge round anime eyes.
			- A tiny simple nose (1 or 2 pixels), a small neat mouth, soft rounded cheeks with soft pink blush,
			  a small smooth chin. No wrinkles, no eye bags, no shadows under the eyes, no lines around the mouth.
			2) LIKENESS - show who this person is with these features of IMAGE 1, gently emphasized:
			- hairstyle, bangs, parting and hair color (the most important), eyebrow shape and thickness,
			  eyes turned up or down at the corners, long or round eyes, single or double eyelids, face shape
			  (round, oval, long, square), lip color, glasses, facial hair, dimples, clearly visible moles.
			- eye size follows the photo inside the range of part 1: smaller eyes in the photo are drawn near 15%,
			  average eyes near 18%, really big eyes near 22%. If the eyes are squeezed by a smile, judge their normal size.
			- Skin tone: keep how fair or tanned this person is compared with other people, but draw everyone
			  one step brighter than in the photo: clear, luminous and healthy, never gray, dull, yellowish or dark.
			  Ignore shadows, sunlight and colored light in the photo.
			- Two different people must never get the same face.
			
			TAKE FROM IMAGE 1 (make it clearly recognizable as this person)
			- Facial expression: the same kind as in the photo (smiling, laughing, neutral...), in its most charming form.
			  A neutral face becomes a calm, gentle look with a hint of a smile, never cold or sad. For a smile with teeth
			  draw one clean white shape, never separate teeth.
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
