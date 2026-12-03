package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.wedding.guestbook.storage.StorageService;

/** 숨긴 캐릭터는 정원 목록에서 "숨김" 표시만 내려가고, 이름·메시지·그림은 내려가지 않는다 (개발자 도구로도 못 보게) */
class CharacterResponseTest {

	private final StorageService storage = mock(StorageService.class);

	@Test
	void 숨긴_캐릭터는_이름_메시지_그림을_빼고_내려준다() {
		GuestCharacter character = GuestCharacter.create(1L, "device");
		ReflectionTestUtils.setField(character, "name", "욕설");
		ReflectionTestUtils.setField(character, "dialogue", "부적절한 메시지");
		ReflectionTestUtils.setField(character, "imageKey", "characters/x/image.png");
		ReflectionTestUtils.setField(character, "hidden", true);

		CharacterResponse response = CharacterResponse.of(character, storage);

		assertThat(response.hidden()).isTrue();
		assertThat(response.name()).isNull();
		assertThat(response.dialogue()).isNull();
		assertThat(response.imageUrl()).isNull();
		assertThat(response.sprite()).isNull();
	}
}
