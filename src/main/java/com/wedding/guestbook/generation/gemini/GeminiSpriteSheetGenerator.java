package com.wedding.guestbook.generation.gemini;

import java.util.List;

import com.wedding.guestbook.generation.SpriteSheetGenerator;

/**
 * Gemini 로 고른 캐릭터 → 걷기 포즈 6개를 한 장(3열 x 2행)에.
 * 12칸 시트로 늘어놓는 일은 ImagePostProcessor.spriteSheet 가 한다 (같은 포즈를 여러 칸에 쓰므로 AI 는 6개만 그린다).
 *
 * <p>한 장에 6포즈를 같이 그리게 하는 이유: 따로 그리면 칸마다 다른 사람처럼 나온다. 한 장 안에서는 얼굴·옷·크기가 비슷하게 유지된다.
 */
public class GeminiSpriteSheetGenerator implements SpriteSheetGenerator {

	/**
	 * IMAGE 1 = 고른 캐릭터(가능하면 192px 로 줄이기 전 AI 원본: 도트가 또렷해서 결과도 또렷하다),
	 * IMAGE 2 = 포즈 템플릿 (얼굴 없는 회색 몸 6개, 첫 칸은 정지 자세).
	 *
	 * <ul>
	 * <li>상체 크기: 칸마다 몸통 길이가 달라 걸을 때 상체가 커졌다 작아졌다 했다 → 몸통 높이·어깨 폭·허리선 높이를 같게 하라고 못 박는다.
	 * <li>도트: 6명을 한 장에 그리면 한 명이 작아서 도트가 잘아졌다 → IMAGE 1 과 같은 큰 도트를 쓰라고 하고, 2K 로 받는다.
	 * <li>방향: 그래도 AI 가 통째로 좌우 반전해 그릴 때가 있어서, 후처리가 칸마다 방향을 재고 맞춘다.
	 * </ul>
	 */
	static final String PROMPT = """
			You will receive two images.
			IMAGE 1 is our game character, standing still. It is the ONLY character to draw.
			IMAGE 2 is a POSE TEMPLATE: six gray figures with blank gray heads in a 3-column by 2-row
			grid. It shows ONLY body poses (where the legs, feet and arms are). It has no face, no hair
			and no clothes on purpose.

			THE MOST IMPORTANT RULES
			- The head, face and hair in every cell must be copied from IMAGE 1, exactly as they are in
			  IMAGE 1. Never invent a different face.
			- Cell 1 (top-left) must be an exact copy of IMAGE 1: the same pose, the same size, the same
			  position. This cell is the standing still frame.
			- The UPPER BODY (head, neck, shoulders and torso down to the waist) is EXACTLY the same size
			  in all six cells: the same torso height, the same shoulder width, the same waist line height.
			  Only the legs, feet and arms move. Never draw the torso longer, shorter, wider or narrower
			  than in cell 1.
			- All six cells use EXACTLY the same body proportions as cell 1: the same head size, the same
			  torso length and width, the same leg length and thickness. Walking poses must not make the
			  legs shorter or the head bigger. Measured from the top of the hair to the soles, a walking
			  pose may be at most 2 pixels shorter than cell 1 (only because the knees bend slightly).

			TASK
			Draw the character of IMAGE 1 in six poses as ONE image: a 3-column by 2-row grid of six
			equal cells, read left to right, top to bottom, exactly like IMAGE 2.
			- Cell 1: an exact copy of IMAGE 1 (standing still).
			- Cells 2 to 6: the same character in the pose of the same cell of IMAGE 2: copy the leg,
			  foot and arm positions of that gray figure exactly.

			IN EVERY CELL
			- Everything except the legs, feet and arms comes from IMAGE 1 and stays identical: the same
			  head, face, expression, hair, head angle, torso, clothes (including the exact pants, skirt
			  and shoes of IMAGE 1), colors, body proportions, pixel style and dark outline.
			- The same character size in every cell: the head and the body exactly as big as in cell 1,
			  drawn at the same scale, so that the six cells can be played as an animation without the
			  character growing or shrinking.
			- Face the same direction as IMAGE 1 and IMAGE 2 (toward the LEFT side of the image).
			  Do not mirror or turn the character.
			- Feet on one shared baseline, empty space around the character; nothing touches the cell
			  edges.
			- Do NOT copy the gray color or the blank head of IMAGE 2.
			- PIXEL ART: draw with exactly the same big square pixel blocks and the same thick dark
			  outline as IMAGE 1. Do not use smaller pixels, finer details, thinner lines or smoother
			  shading than IMAGE 1 in any cell.

			OUTPUT
			- Background: one plain solid magenta color #FF00FF everywhere.
			- No grid lines, borders, numbers, text, shadows or floor.
			""";

	/** 포즈 템플릿 (classpath): 3x2, 마젠타 바탕 960x640. 만드는 법은 tools/character-art/README.md */
	public static final String POSE_TEMPLATE = "generation/walk-poses.png";

	private final GeminiClient gemini;
	private final byte[] poseTemplate;

	public GeminiSpriteSheetGenerator(GeminiClient gemini, byte[] poseTemplate) {
		this.gemini = gemini;
		this.poseTemplate = GeminiCandidateGenerator.requireImage(poseTemplate, POSE_TEMPLATE);
	}

	@Override
	public byte[] generateSpriteSheet(byte[] character) {
		return gemini.generateImage(PROMPT, List.of(
						new GeminiClient.Image(GeminiClient.mimeTypeOf(character), character), // IMAGE 1
						new GeminiClient.Image("image/png", poseTemplate)), // IMAGE 2
						"3:2", "2K") // 1K 는 한 칸이 370px 남짓이라 192px 로 줄이면 도트가 흐렸다
				// 사진이 아니라 우리가 만든 캐릭터라 거절될 이유가 적다 → 일시적 실패로 보고 워커가 다시 시도
				.orElseThrow(() -> new IllegalStateException("Gemini 걷기 응답에 이미지가 없습니다"));
	}
}
