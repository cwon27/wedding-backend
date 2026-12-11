package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface GuestCharacterRepository extends JpaRepository<GuestCharacter, UUID> {

	List<GuestCharacter> findByGuestbookIdOrderByUpdatedAtAsc(Long guestbookId);

	/** since 와 같은 시각도 포함한다 (프론트는 id 로 중복을 덮어쓴다) */
	List<GuestCharacter> findByGuestbookIdAndUpdatedAtGreaterThanEqualOrderByUpdatedAtAsc(
			Long guestbookId, OffsetDateTime since);

	Optional<GuestCharacter> findByGuestbookIdAndDeviceId(Long guestbookId, String deviceId);

	/**
	 * 보관 기간이 끝나면 지울 캐릭터 (RetentionCleanup): 포트폴리오 활용에 동의하지 않은 캐릭터 + 관리자가 삭제한 캐릭터.
	 * 관리자가 삭제한 캐릭터는 포트폴리오에 동의했어도 다시 보일 일이 없어 같이 지운다. 이미 지운 캐릭터도 다시 걸리지만 비울 것이 없다
	 */
	@Query("""
			select c from GuestCharacter c
			where c.guestbookId = :guestbookId and (c.portfolioConsent = false or c.deleted = true)
			""")
	List<GuestCharacter> findPurgeTargets(Long guestbookId);

	/** 실패한 뒤 오래 남아 있는 사진 (FailedPhotoCleanup) */
	List<GuestCharacter> findByStatusAndPhotoKeyIsNotNullAndUpdatedAtBefore(CharacterStatus status, java.time.OffsetDateTime before);

	/** 하객 수. 관리자가 삭제한 캐릭터는 세지 않는다 (현황, 만들기 인원 상한이 같이 쓴다) */
	long countByGuestbookIdAndDeletedFalse(Long guestbookId);

	List<GuestCharacter> findByGuestbookIdOrderByCreatedAtDesc(Long guestbookId);

	/** 후보 선택. 마찬가지로 "선택 중" 상태일 때 한 번만 성공한다 */
	@Modifying(clearAutomatically = true)
	@Query("""
			update GuestCharacter c
			set c.imageKey = :imageKey, c.name = :name, c.dialogue = :dialogue, c.status = :to, c.updatedAt = :now
			where c.id = :id and c.status = :from
			""")
	int choose(UUID id, String imageKey, String name, String dialogue, CharacterStatus from, CharacterStatus to,
			OffsetDateTime now);

	/**
	 * 실패 후 다시 만들기. FAILED 이고 횟수가 남았을 때 한 번만 성공한다 (버튼 연타해도 작업이 하나만 생긴다).
	 * clearAutomatically: 이 UPDATE 뒤에 같은 캐릭터를 다시 읽으면 바뀐 값을 보게 한다.
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update GuestCharacter c
			set c.status = :to, c.failureReason = null, c.retryCount = c.retryCount + 1, c.updatedAt = :now
			where c.id = :id and c.status = com.wedding.guestbook.character.CharacterStatus.FAILED
			  and c.retryCount < :maxRetries
			""")
	int startRetry(UUID id, CharacterStatus to, int maxRetries, OffsetDateTime now);

	/**
	 * AI 를 쓸 수 없어서(AI_UNAVAILABLE) 실패한 캐릭터의 다시 만들기: 횟수를 올리지도 검사하지도 않는다 (하객 잘못이 아니다).
	 * 실패 이유도 WHERE 에 넣어서, 다른 이유로 실패한 캐릭터는 이 길로 횟수를 피해 가지 못한다. 연타해도 한 번만 성공한다
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update GuestCharacter c
			set c.status = :to, c.failureReason = null, c.updatedAt = :now
			where c.id = :id and c.status = com.wedding.guestbook.character.CharacterStatus.FAILED
			  and c.failureReason = com.wedding.guestbook.character.FailureReason.AI_UNAVAILABLE
			""")
	int startRetryWithoutCount(UUID id, CharacterStatus to, OffsetDateTime now);
}
