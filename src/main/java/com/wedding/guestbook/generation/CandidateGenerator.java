package com.wedding.guestbook.generation;

/**
 * 1단계: 하객 사진 → 닮은 정면 픽셀 캐릭터 후보.
 * 구현체는 app.generation.candidates 설정으로 고른다 (GenerationConfig 참고).
 *
 * <p>한 번에 한 장씩 만든다. 칸(slot)마다 따로 만들고 성공한 장은 바로 저장한다 (CharacterGenerationProcessor).
 * 지금은 1칸이지만 칸 구조는 그대로 둬서, 장 수를 다시 늘려도 처리기는 그대로 쓴다.
 */
public interface CandidateGenerator {

	/** 하객마다 캐릭터 1장. 예전엔 4장 중에 골랐는데 고르는 단계를 없앴다 (사진 → 캐릭터 → 이름·메시지) */
	int CANDIDATE_COUNT = 1;

	/**
	 * @param photo         하객 사진
	 * @param photoMimeType image/jpeg, image/png, image/webp
	 * @param slot          몇 번째 후보인지 (0 ~ CANDIDATE_COUNT-1)
	 * @return 후보 이미지 1장. 크기와 배경은 생성기마다 달라도 되고, ImagePostProcessor 가 맞춘다
	 * @throws PhotoRejectedException AI 가 이 사진을 거절한 경우 (재시도해도 소용없음)
	 */
	byte[] generateCandidate(byte[] photo, String photoMimeType, int slot);
}
