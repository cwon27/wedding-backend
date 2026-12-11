package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.wedding.guestbook.storage.StorageService;

/** 프론트 @wedding/api 의 Character 타입과 같은 모양 */
public record CharacterResponse(
		UUID id,
		String name,
		String dialogue,
		String status,
		String imageUrl,
		Sprite sprite,
		boolean deleted,
		OffsetDateTime createdAt) {

	public record Sprite(String url, int columns, int rows) {
	}

	public record SyncResponse(List<CharacterResponse> characters, String syncCursor) {
	}

	public static CharacterResponse of(GuestCharacter c, StorageService storage) {
		if (c.isDeleted()) {
			// 하객 화면은 hidden 만 보고 정원에서 뺀다. 숨긴 이름·메시지·그림은 응답에 싣지 않는다 (개발자 도구로도 못 보게)
			return new CharacterResponse(c.getId(), null, null, c.getStatus().name().toLowerCase(Locale.ROOT), null, null,
					true, c.getCreatedAt());
		}
		return full(c, c.getImageKey(), storage);
	}

	/** 관리자 화면용: 삭제한 캐릭터도 내용을 그대로. imageKey 는 이름을 쓰기 전이면 후보 그림 (CharacterService.imageForAdmin) */
	public static CharacterResponse full(GuestCharacter c, String imageKey, StorageService storage) {
		Sprite sprite = c.getSpriteKey() == null ? null
				: new Sprite(storage.publicUrl(c.getSpriteKey()), c.getSpriteColumns(), c.getSpriteRows());
		return new CharacterResponse(
				c.getId(),
				c.getName(),
				c.getDialogue(),
				c.getStatus().name().toLowerCase(Locale.ROOT),
				imageKey == null ? null : storage.publicUrl(imageKey),
				sprite,
				c.isDeleted(),
				c.getCreatedAt());
	}
}
