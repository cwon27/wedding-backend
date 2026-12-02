package com.wedding.guestbook.generation;

/**
 * 1단계: 하객 사진 → 닮은 정면 픽셀 캐릭터 후보.
 * 구현체는 app.generation.candidates 설정으로 고른다 (GenerationConfig 참고).
 *
 * <p>한 번에 한 장씩 만든다. 4장을 한꺼번에 받으면 1장만 실패해도 4장을 다 버리고 다시 만들어야 해서,
 * 칸(slot)마다 따로 만들고 성공한 장은 바로 저장한다 (CharacterGenerationProcessor).
 */
public interface CandidateGenerator {

	int CANDIDATE_COUNT = 4;

	/**
	 * @param photo         하객 사진
	 * @param photoMimeType image/jpeg, image/png, image/webp
	 * @param slot          몇 번째 후보인지 (0 ~ CANDIDATE_COUNT-1)
	 * @return 후보 이미지 1장. 크기와 배경은 생성기마다 달라도 되고, ImagePostProcessor 가 맞춘다
	 * @throws PhotoRejectedException AI 가 이 사진을 거절한 경우 (재시도해도 소용없음)
	 */
	byte[] generateCandidate(byte[] photo, String photoMimeType, int slot);
}
