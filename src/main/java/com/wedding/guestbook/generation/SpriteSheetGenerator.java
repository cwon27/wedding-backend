package com.wedding.guestbook.generation;

/**
 * 2단계: 하객이 고른 캐릭터 → 걷기 포즈 6개 한 장.
 * 구현체는 app.generation.sprite 설정으로 고른다 (GenerationConfig 참고).
 */
public interface SpriteSheetGenerator {

	/**
	 * @param character 고른 캐릭터. 가능하면 192px 로 줄이기 전의 AI 원본(JPEG), 없으면 후보 PNG
	 * @return 걷기 포즈 6개를 3열 x 2행으로 그린 한 장 (단색 배경). 첫 칸은 정지 자세.
	 *         12칸 시트로 늘어놓는 일은 ImagePostProcessor.spriteSheet 가 한다
	 */
	byte[] generateSpriteSheet(byte[] character);
}
