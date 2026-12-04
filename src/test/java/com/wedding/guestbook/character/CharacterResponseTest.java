package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.wedding.guestbook.storage.StorageService;

/** 삭제한 캐릭터는 정원 목록에 "삭제됨" 표시만 내려간다 (다른 하객 화면이 정원에서 빼도록). 이름·메시지·그림은 내려가지 않는다 */
class CharacterResponseTest {

	private final StorageService storage = mock(StorageService.class);

	@Test
	void 삭제한_캐릭터는_이름_메시지_그림을_빼고_내려준다() {
		GuestCharacter character = GuestCharacter.create(1L, "device");
		ReflectionTestUtils.setField(character, "name", "욕설");
		ReflectionTestUtils.setField(character, "dialogue", "부적절한 메시지");
		ReflectionTestUtils.setField(character, "imageKey", "characters/x/image.png");
		ReflectionTestUtils.setField(character, "deleted", true);

		CharacterResponse response = CharacterResponse.of(character, storage);

		assertThat(response.deleted()).isTrue();
		assertThat(response.name()).isNull();
		assertThat(response.dialogue()).isNull();
		assertThat(response.imageUrl()).isNull();
		assertThat(response.sprite()).isNull();
	}
}
