package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.storage.StorageService;

/**
 * 사진은 개인정보라 캐릭터를 만들면 바로 지운다. 일시적 오류로 실패한 경우만 "같은 사진으로 다시 시도" 를 위해 남기는데,
 * 그것도 1시간(KEEP)이 지나면 지운다 — 다시 시도하지 않고 떠난 하객의 사진이 서버에 계속 남지 않게.
 */
class FailedPhotoCleanupTest {

	private final GuestCharacterRepository characters = mock(GuestCharacterRepository.class);
	private final StorageService storage = mock(StorageService.class);
	private final FailedPhotoCleanup cleanup = new FailedPhotoCleanup(characters, storage, new DirectTransactionTemplate());

	@Test
	void 실패한_지_1시간이_지난_캐릭터의_사진을_지운다() {
		GuestCharacter failed = GuestCharacter.create(1L, "device");
		failed.attachPhoto("characters/x/photo.jpg");
		failed.generationFailed(FailureReason.SERVICE_ERROR);
		when(characters.findByStatusAndPhotoKeyIsNotNullAndUpdatedAtBefore(eq(CharacterStatus.FAILED), any()))
				.thenReturn(List.of(failed));

		cleanup.run();

		assertThat(failed.getPhotoKey()).isNull(); // DB 에서도 떼어 낸다 (다시 시도하면 새 사진을 고르게)
		verify(storage).delete("characters/x/photo.jpg");
		ArgumentCaptor<OffsetDateTime> before = ArgumentCaptor.forClass(OffsetDateTime.class);
		verify(characters).findByStatusAndPhotoKeyIsNotNullAndUpdatedAtBefore(eq(CharacterStatus.FAILED), before.capture());
		assertThat(before.getValue()).isCloseTo(OffsetDateTime.now().minus(FailedPhotoCleanup.KEEP), within(5, ChronoUnit.SECONDS));
	}

	@Test
	void 지울_사진이_없으면_아무것도_하지_않는다() {
		when(characters.findByStatusAndPhotoKeyIsNotNullAndUpdatedAtBefore(any(), any())).thenReturn(List.of());

		cleanup.run();

		verify(storage, never()).delete(any());
	}

	/** 실제 트랜잭션 없이 콜백만 실행 */
	private static class DirectTransactionTemplate extends TransactionTemplate {
		@Override
		public <T> T execute(TransactionCallback<T> action) {
			return action.doInTransaction(mock(TransactionStatus.class));
		}
	}
}
