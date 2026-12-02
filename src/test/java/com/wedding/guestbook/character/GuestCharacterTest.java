package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 실패와 다시 만들기 관련 상태 규칙 */
class GuestCharacterTest {

	private final GuestCharacter character = GuestCharacter.create(1L, "device", "하객", "축하해요");

	@Test
	void 처음에는_실패_후_다시_만들기가_2번_남아_있다() {
		assertThat(character.retriesLeft()).isEqualTo(GuestCharacter.MAX_RETRIES).isEqualTo(2);
	}

	@Test
	void 실패하면_이유가_남는다() {
		character.generationFailed(FailureReason.PHOTO_REJECTED);

		assertThat(character.getStatus()).isEqualTo(CharacterStatus.FAILED);
		assertThat(character.getFailureReason()).isEqualTo(FailureReason.PHOTO_REJECTED);
	}

	@Test
	void 실패_후_기본_캐릭터로_바꾸면_실패_이유는_지워진다() {
		character.generationFailed(FailureReason.SERVICE_ERROR);

		character.replaceFailedWithPreset(CharacterPreset.FEMALE);

		assertThat(character.getStatus()).isEqualTo(CharacterStatus.COMPLETE);
		assertThat(character.getFailureReason()).isNull();
	}

	@Test
	void 사진을_떼어내면_키를_돌려주고_비운다() {
		character.attachPhoto("characters/x/photo.jpg");

		assertThat(character.detachPhoto()).isEqualTo("characters/x/photo.jpg");
		assertThat(character.getPhotoKey()).isNull();
		assertThat(character.detachPhoto()).isNull();
	}
}
