package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.wedding.guestbook.generation.SheetIssue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "guest_character")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GuestCharacter {

	/**
	 * 실패한 뒤 다시 만들 수 있는 횟수 (기기당). 기기당 캐릭터는 1개라 다 쓰면 그 기기는 더 만들 수 없다.
	 * 일반 하객에게는 넉넉하고(서버가 일시적 오류를 이미 3번씩 자동 재시도한다), 장난으로 계속 누르는 비용은 막는 값.
	 */
	public static final int MAX_RETRIES = 5;

	@Id
	private UUID id;

	private Long guestbookId;

	private String deviceId;

	/** 후보를 고를 때 입력한다 (예시 방명록과 같은 순서). 그 전에는 null */
	private String name;

	private String dialogue;

	@Enumerated(EnumType.STRING)
	private CharacterStatus status;

	/** 실패했을 때만 값이 있다 */
	@Enumerated(EnumType.STRING)
	private FailureReason failureReason;

	/** 실패 후 다시 만들기를 쓴 횟수 */
	private int retryCount;

	/** 후보를 다 만들면 지운다 (개인정보). 다시 시도에 필요한 동안만 남는다 */
	private String photoKey;

	private String imageKey;

	private String spriteKey;

	private Short spriteColumns;

	private Short spriteRows;

	/** 걷기 시트 자동 검사 결과: SheetIssue 이름을 쉼표로 이은 값. null 이면 문제 없음 */
	private String spriteIssues;

	/** 삭제 표시. 정원·방명록 목록에서 빠진다. 관리자 삭제는 내용을 남기고(복구할 수 있게), 보관 기간이 끝난 비동의 캐릭터는 내용까지 비운다 */
	private boolean deleted;

	/** 필수 동의(개인정보 수집·이용, 국외 이전)를 한 시각. 이 기능 전에 만든 캐릭터는 null */
	private OffsetDateTime consentedAt;

	/** 선택 동의: 만든 캐릭터와 방명록 화면(이름·메시지 포함)을 제작자 포트폴리오에 써도 되는지 */
	private boolean portfolioConsent;

	@Column(updatable = false)
	private OffsetDateTime createdAt;

	/** 폴링(since)의 기준. 상태가 바뀔 때마다 갱신된다 */
	private OffsetDateTime updatedAt;

	/** 사진으로 만들기 시작. 이름과 메시지는 후보를 고를 때 받는다 */
	public static GuestCharacter create(Long guestbookId, String deviceId) {
		GuestCharacter c = new GuestCharacter();
		c.id = UUID.randomUUID();
		c.guestbookId = guestbookId;
		c.deviceId = deviceId;
		c.status = CharacterStatus.PENDING_CANDIDATES;
		return c;
	}

	/** 관리자 삭제: 표시만 켠다. 이름·메시지·그림은 그대로라 표시만 끄면 복구된다 */
	void markDeleted() {
		deleted = true;
	}

	/** 보관 기간이 끝나 지움: 그림 파일 키·이름·메시지를 비운다. 지울 파일 키는 부르기 전에 꺼내 둔다 (CharacterService) */
	void purge() {
		name = null;
		dialogue = null;
		photoKey = null;
		imageKey = null;
		spriteKey = null;
		spriteColumns = null;
		spriteRows = null;
		spriteIssues = null;
		deleted = true;
	}

	/** 사진 고르기 화면의 동의를 기록한다. 필수 동의는 CharacterService 가 확인한 뒤에만 부른다 */
	void agree(boolean portfolio) {
		consentedAt = OffsetDateTime.now();
		portfolioConsent = portfolio;
	}

	void attachPhoto(String key) {
		photoKey = key;
	}

	void candidatesReady() {
		status = CharacterStatus.CHOOSING;
	}

	/** @param issues 걷기 시트 자동 검사에서 걸린 점 (관리자 화면의 "확인 필요") */
	void spriteReady(String key, int columns, int rows, List<SheetIssue> issues) {
		spriteIssues = issues.isEmpty() ? null : issues.stream().map(Enum::name).collect(Collectors.joining(","));
		spriteKey = key;
		spriteColumns = (short) columns;
		spriteRows = (short) rows;
		status = CharacterStatus.COMPLETE;
	}

	/** 사진을 저장소 키에서 떼어 내고 그 키를 돌려준다. 파일 삭제는 호출한 쪽이 트랜잭션 밖에서 한다 */
	String detachPhoto() {
		String key = photoKey;
		photoKey = null;
		return key;
	}

	void generationFailed(FailureReason reason) {
		status = CharacterStatus.FAILED;
		failureReason = reason;
	}


	/** 걷기 시트 자동 검사에서 걸린 점. 없으면 빈 목록 */
	public List<SheetIssue> spriteIssues() {
		return spriteIssues == null ? List.of() : Arrays.stream(spriteIssues.split(",")).map(SheetIssue::valueOf).toList();
	}

	public int retriesLeft() {
		return Math.max(0, MAX_RETRIES - retryCount);
	}

	@PrePersist
	void onCreate() {
		createdAt = updatedAt = OffsetDateTime.now();
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = OffsetDateTime.now();
	}
}
