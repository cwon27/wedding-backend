package com.wedding.guestbook.character;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.wedding.guestbook.storage.StorageService;

/** 캐릭터 만들기 화면용: 내 캐릭터의 진행 상태. 프론트 @wedding/api 의 MyCharacter 와 같은 모양 */
public record MyCharacterResponse(
		UUID id,
		String name,
		String dialogue,
		String status,
		List<Candidate> candidates,
		Long queuePosition,
		String imageUrl,
		CharacterResponse.Sprite sprite,
		String failureReason, // 실패했을 때만: photo_rejected | service_error
		int retriesLeft,      // 실패 후 다시 만들 수 있는 남은 횟수
		boolean deleted,      // 관리자가 삭제함: 만들기 창이 "정원에서 내려졌어요" 안내를 띄운다
		boolean hasPhoto) {   // 다시 쓸 원본 사진이 남아 있는지. 실패 후 1시간이 지나면 지워져서 다시 시도하려면 사진을 새로 골라야 한다

	public record Candidate(long id, String url) {
	}

	public static MyCharacterResponse of(GuestCharacter c, CharacterService service, StorageService storage) {
		CharacterResponse base = CharacterResponse.of(c, storage);
		return new MyCharacterResponse(
				c.getId(),
				c.getName(),
				c.getDialogue(),
				c.getStatus().name().toLowerCase(Locale.ROOT),
				service.currentCandidates(c).stream()
						.map(cand -> new Candidate(cand.getId(), storage.publicUrl(cand.getImageKey())))
						.toList(),
				service.queuePosition(c),
				base.imageUrl(),
				base.sprite(),
				c.getFailureReason() == null ? null : c.getFailureReason().name().toLowerCase(Locale.ROOT),
				c.retriesLeft(),
				c.isDeleted(),
				c.getPhotoKey() != null);
	}
}
