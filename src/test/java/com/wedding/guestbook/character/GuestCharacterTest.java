package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 실패와 다시 만들기 관련 상태 규칙 */
class GuestCharacterTest {

	private final GuestCharacter character = GuestCharacter.create(1L, "device", "하객", "축하해요");

	@Test
	void 처음에는_실패_후_다시_만들기가_5번_남아_있다() {
		// 기본 캐릭터가 없어서 다 쓰면 그 기기는 더 만들 수 없다. 일반 하객은 넉넉하게, 장난으로 누르는 비용은 막는 횟수
		assertThat(character.retriesLeft()).isEqualTo(GuestCharacter.MAX_RETRIES).isEqualTo(5);
	}

	@Test
	void 실패하면_이유가_남는다() {
		character.generationFailed(FailureReason.PHOTO_REJECTED);

		assertThat(character.getStatus()).isEqualTo(CharacterStatus.FAILED);
		assertThat(character.getFailureReason()).isEqualTo(FailureReason.PHOTO_REJECTED);
	}

	@Test
	void 사진을_떼어내면_키를_돌려주고_비운다() {
		character.attachPhoto("characters/x/photo.jpg");

		assertThat(character.detachPhoto()).isEqualTo("characters/x/photo.jpg");
		assertThat(character.getPhotoKey()).isNull();
		assertThat(character.detachPhoto()).isNull();
	}
}
