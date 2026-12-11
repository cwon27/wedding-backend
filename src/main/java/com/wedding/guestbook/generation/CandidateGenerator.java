package com.wedding.guestbook.generation;

/**
 * 1단계: 하객 사진 → 닮은 정면 픽셀 캐릭터 후보.
 * 구현체는 app.generation.candidates 설정으로 고른다 (GenerationConfig 참고).
 *
 * <p>한 번에 한 장씩 만든다. 칸(slot)마다 따로 만들고 성공한 장은 바로 저장한다 (CharacterGenerationProcessor).
 * 장 수를 바꿔도 처리기는 그대로 쓴다.
 */
public interface CandidateGenerator {

	/**
	 * 하객마다 후보 2장을 만들어 고르게 한다 (2026-12-11 사용자). 4장 → 1장(고르는 단계 없음)으로 줄였다가,
	 * 한 장뿐이면 마음에 안 들 때 그냥 나가는 하객이 있어서 2장으로 늘렸다. 한 명당 약 $0.034 더 든다
	 */
	int CANDIDATE_COUNT = 2;

	/**
	 * @param photo         하객 사진
	 * @param photoMimeType image/jpeg, image/png, image/webp
	 * @param slot          몇 번째 후보인지 (0 ~ CANDIDATE_COUNT-1)
	 * @return 후보 이미지 1장. 크기와 배경은 생성기마다 달라도 되고, ImagePostProcessor 가 맞춘다
	 * @throws PhotoRejectedException AI 가 이 사진을 거절한 경우 (재시도해도 소용없음)
	 */
	byte[] generateCandidate(byte[] photo, String photoMimeType, int slot);
}
