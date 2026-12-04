package com.wedding.guestbook.character;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 실패한 캐릭터의 원본 사진 지우기.
 *
 * <p>사진은 개인정보라 캐릭터가 만들어지면 바로 지운다 (CharacterGenerationProcessor). 일시적 오류(시간 초과 등)로 실패한 경우만
 * "같은 사진으로 다시 시도" 를 위해 남기는데, 다시 시도하지 않고 떠난 하객의 사진이 계속 남지 않게 KEEP(1시간)이 지나면 지운다.
 * 그 뒤에 다시 시도하면 서버가 PHOTO_REQUIRED 로 사진을 다시 고르게 한다 (CharacterService.retry).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FailedPhotoCleanup {

	static final Duration KEEP = Duration.ofHours(1);

	private final GuestCharacterRepository characters;
	private final StorageService storage;
	private final TransactionTemplate tx;

	@Scheduled(fixedDelay = 10, timeUnit = java.util.concurrent.TimeUnit.MINUTES)
	public void run() {
		List<String> keys = tx.execute(status -> characters
				.findByStatusAndPhotoKeyIsNotNullAndUpdatedAtBefore(CharacterStatus.FAILED, OffsetDateTime.now().minus(KEEP))
				.stream()
				.map(GuestCharacter::detachPhoto)
				.toList());
		// 파일은 DB 가 바뀐 뒤에 지운다 (트랜잭션이 롤백됐는데 파일만 지워지면 되돌릴 수 없다)
		for (String key : keys) {
			storage.delete(key);
		}
		if (!keys.isEmpty()) {
			log.info("실패한 캐릭터의 사진 {}장 삭제 ({} 지남)", keys.size(), KEEP);
		}
	}
}
