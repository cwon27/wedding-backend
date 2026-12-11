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
	 * <li>상체 고정 (2026-12-11): 운영 하객 11명을 재 보니 칸이 바뀔 때마다 상체 그림의 절반이 달라져 걸을 때 어수선했고, 손에 든 겉옷이 빠지기도 했다.
	 *     팔을 흔들지 않고 상체를 첫 칸 그대로 두게 한다. AI 는 글보다 그림을 따르므로 포즈 템플릿도 6칸의 상체를 똑같이 만들었다 (tools/character-art/walk_poses.py).
	 * <li>치마: 템플릿이 바지라서 긴 원피스가 걷는 칸에서 바지처럼 갈라졌다 → 템플릿의 바지는 발 위치만 알려 주는 것이라고 하고, 치마는 한 장의 천으로 두게 한다.
	 * <li>도트: 6명을 한 장에 그리면 한 명이 작아서 도트가 잘아졌다 → IMAGE 1 과 같은 도트 크기를 쓰라고 하고(더 굵게도 잘게도 아니게), 2K 로 받는다.
	 * <li>방향: 그래도 AI 가 통째로 좌우 반전해 그릴 때가 있어서, 후처리가 칸마다 방향을 재고 맞춘다.
	 * <li>머리와 몸 방향: 머리는 6칸 모두 같은 쪽인데 몸통(지퍼·소매 줄무늬·어깨)만 칸마다 반대로 돌린 시트가 나왔다 (2026-12-08).
	 *     칸을 뒤집으면 머리도 같이 뒤집혀서 후처리로는 못 고친다 → "ONE DIRECTION" 규칙으로 머리와 몸을 같은 쪽으로, 한쪽에만 있는 무늬는 같은 자리에.
	 * </ul>
	 */
	static final String PROMPT = """
			You will receive two images.
			IMAGE 1 is our game character, standing still. It is the ONLY character to draw.
			IMAGE 2 is a POSE TEMPLATE: six gray figures with blank gray heads in a 3-column by 2-row
			grid. It shows ONLY where the legs and feet are. Its upper body is the same in all six cells.
			It has no face and no hair on purpose, and its plain shirt and trousers are not clothes to copy.

			THE MOST IMPORTANT RULES
			- The head, face and hair in every cell must be copied from IMAGE 1, exactly as they are in
			  IMAGE 1. Never invent a different face.
			- Cell 1 (top-left) must be an exact copy of IMAGE 1: the same pose, the same size, the same
			  position. This cell is the standing still frame.
			- THE UPPER BODY IS FROZEN: everything above the waist is the same picture in all six cells, as if it
			  was copied and pasted from cell 1: the head, hair, neck, shoulders, torso, BOTH ARMS AND HANDS, sleeves,
			  folds, shading, and everything the character holds or carries (bag, jacket, phone, flowers).
			  The arms do not swing and the hands stay where they are in cell 1. The torso does not lean, turn or shift
			  sideways under the head: the same shoulder width, the same waist line, the same place in the cell.
			  Only the legs and feet move, like a paper doll whose legs are the only moving part.
			- SKIRTS AND DRESSES: look at what the character of IMAGE 1 wears below the waist and keep it in every cell.
			  If it is a skirt or a dress, the trousers of IMAGE 2 only tell you where the feet go. Never turn a skirt into trousers
			  and never split it between the legs: it stays one single piece of cloth with the same length, the same hem height,
			  the same color and pattern as in IMAGE 1. Only the hem sways a little with the step, and only the parts of the legs
			  and shoes that are visible below the hem in IMAGE 1 change. With a long skirt almost nothing but the shoes moves.
			  Long coats and long shirts keep their shape in the same way.
			- All six cells use EXACTLY the same body proportions as cell 1: the same head size, the same
			  torso length and width, the same leg length and thickness. Walking poses must not make the
			  legs shorter or the head bigger. Measured from the top of the hair to the soles, a walking
			  pose may be at most 2 pixels shorter than cell 1 (only because the knees bend slightly).
			- ONE DIRECTION: in all six cells the whole character is turned toward the LEFT exactly like
			  cell 1: the head, the face, the chest, the shoulders, the hips and the feet. In every cell
			  the head and the body always turn the same way; never draw the chest or shoulders turned to
			  the other side than the head. Details that are only on one side of the outfit or the hair
			  (stripes, pockets, zipper, prints, bag strap, ponytail, parting) stay on the same side in all six cells,
			  exactly where they are in IMAGE 1.

			TASK
			Draw the character of IMAGE 1 in six poses as ONE image: a 3-column by 2-row grid of six
			equal cells, read left to right, top to bottom, exactly like IMAGE 2.
			- Cell 1: an exact copy of IMAGE 1 (standing still).
			- Cells 2 to 6: the frozen upper body of cell 1, with the legs and feet placed like the same cell
			  of IMAGE 2.

			IN EVERY CELL
			- Everything except the legs and feet comes from IMAGE 1 and stays identical: the same
			  head, face, expression, hair, head angle, torso, arms, hands, clothes (including the exact pants, skirt
			  and shoes of IMAGE 1), colors, body proportions, pixel style and dark outline.
			- The same character size in every cell: the head and the body exactly as big as in cell 1,
			  drawn at the same scale, so that the six cells can be played as an animation without the
			  character growing or shrinking.
			- Face the same direction as IMAGE 1 and IMAGE 2 (toward the LEFT side of the image).
			  Do not mirror or turn the character.
			- Feet on one shared baseline, empty space around the character; nothing touches the cell
			  edges.
			- Do NOT copy the gray color or the blank head of IMAGE 2.
			- PIXEL ART: draw every cell with exactly the same pixel size and the same black outline as IMAGE 1,
			  neither bigger and blockier nor smaller and smoother, and with the same shading as IMAGE 1.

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
