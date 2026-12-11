package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wedding.guestbook.generation.SheetIssue;
import com.wedding.guestbook.storage.StorageService;

class AdminCharacterResponseTest {

	@Test
	void 관리자에게만_포트폴리오_동의와_확인할_점을_알려_준다() {
		GuestCharacter character = GuestCharacter.create(1L, "device");
		character.agree(true);
		character.spriteReady("characters/x/sprite-a.webp", 4, 3, List.of(SheetIssue.FACE_SIZE, SheetIssue.HOLES));

		AdminCharacterResponse response = AdminCharacterResponse.of(character, null, mock(StorageService.class));

		assertThat(response.portfolioConsent()).isTrue();
		assertThat(response.spriteIssues()).containsExactly("face_size", "holes");
		// 하객용 응답에는 이런 칸이 아예 없다
		assertThat(CharacterResponse.class.getRecordComponents()).extracting("name")
				.doesNotContain("portfolioConsent", "spriteIssues");
	}
}
