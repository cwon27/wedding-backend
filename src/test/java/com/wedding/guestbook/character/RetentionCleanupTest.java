package com.wedding.guestbook.character;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wedding.guestbook.storage.StorageService;

/**
 * 동의 문구대로 포트폴리오 활용에 동의하지 않은 캐릭터(와 관리자가 삭제한 캐릭터)는 보관 기간(2027-05-01, 예식 4월 10일 뒤)이 지나면 지운다.
 * 사람이 잊어도 지워지게 서버가 날짜를 보고 스스로 지운다.
 */
class RetentionCleanupTest {

	private static final OffsetDateTime DELETE_AT = OffsetDateTime.parse("2027-05-01T00:00:00+09:00");

	private final CharacterService service = mock(CharacterService.class);
	private final StorageService storage = mock(StorageService.class);
	private final RetentionCleanup cleanup = new RetentionCleanup(service, storage, DELETE_AT);

	@Test
	void 보관_기간_전에는_아무것도_지우지_않는다() {
		cleanup.run(DELETE_AT.minusSeconds(1));

		verify(service, never()).purgeExpired();
	}

	@Test
	void 보관_기간이_지나면_지울_캐릭터의_파일을_지운다() {
		when(service.purgeExpired()).thenReturn(List.of("characters/x/sprite.png", "characters/y/photo.jpg"));

		cleanup.run(DELETE_AT);

		verify(storage).delete("characters/x/sprite.png");
		verify(storage).delete("characters/y/photo.jpg");
	}
}
