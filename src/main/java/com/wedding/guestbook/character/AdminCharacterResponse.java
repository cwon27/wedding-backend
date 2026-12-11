package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.wedding.guestbook.storage.StorageService;

/**
 * 관리자 화면용 캐릭터. 삭제한 캐릭터도 내용을 그대로 담고, 하객용 응답(CharacterResponse)에 없는 값을 더한다.
 *
 * @param portfolioConsent 포트폴리오 활용에 동의했는지
 * @param spriteIssues     걷기 시트 자동 검사에서 걸린 점 (face_size, clothes_color, holes). 없으면 빈 목록
 */
public record AdminCharacterResponse(UUID id, String name, String dialogue, String status, String imageUrl,
		CharacterResponse.Sprite sprite, boolean deleted, OffsetDateTime createdAt, boolean portfolioConsent,
		List<String> spriteIssues) {

	/** @param imageKey 보여 줄 그림. 이름을 쓰기 전이면 후보 그림 (CharacterService.imageForAdmin) */
	public static AdminCharacterResponse of(GuestCharacter c, String imageKey, StorageService storage) {
		CharacterResponse base = CharacterResponse.full(c, imageKey, storage);
		return new AdminCharacterResponse(base.id(), base.name(), base.dialogue(), base.status(), base.imageUrl(), base.sprite(),
				base.deleted(), base.createdAt(), c.isPortfolioConsent(),
				c.spriteIssues().stream().map(i -> i.name().toLowerCase(Locale.ROOT)).toList());
	}
}
