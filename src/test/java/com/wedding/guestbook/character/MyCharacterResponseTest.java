package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

import com.wedding.guestbook.storage.StorageService;

/**
 * 실패한 뒤 다시 쓸 사진이 남아 있는지(hasPhoto) 알려 준다.
 * 사진은 실패하고 1시간이 지나면 지워져서(FailedPhotoCleanup), 하객 화면이 처음부터 "사진을 다시 골라 주세요" 를 보여 주려면 알아야 한다.
 */
class MyCharacterResponseTest {

	private final CharacterService service = mock(CharacterService.class);
	private final StorageService storage = mock(StorageService.class);

	@Test
	void 사진이_남아_있으면_hasPhoto() {
		GuestCharacter character = GuestCharacter.create(1L, "device");
		character.attachPhoto("characters/x/photo.jpg");
		character.generationFailed(FailureReason.SERVICE_ERROR);

		assertThat(MyCharacterResponse.of(character, service, storage).hasPhoto()).isTrue();
	}

	@Test
	void 사진이_지워졌으면_hasPhoto_가_아니다() {
		GuestCharacter character = GuestCharacter.create(1L, "device");
		character.attachPhoto("characters/x/photo.jpg");
		character.generationFailed(FailureReason.SERVICE_ERROR);
		character.detachPhoto(); // 1시간 뒤 정리 작업이 떼어 낸 상태

		assertThat(MyCharacterResponse.of(character, service, storage).hasPhoto()).isFalse();
	}
}
