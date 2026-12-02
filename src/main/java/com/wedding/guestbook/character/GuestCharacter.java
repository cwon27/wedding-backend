package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.UUID;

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

	/** 실패한 뒤 다시 만들 수 있는 횟수 (기기당). 거절되는 사진을 계속 올려 비용이 새는 것을 막는다 */
	public static final int MAX_RETRIES = 2;

	@Id
	private UUID id;

	private Long guestbookId;

	private String deviceId;

	private String name;

	private String dialogue;

	@Enumerated(EnumType.STRING)
	private CharacterStatus status;

	/** 기본 캐릭터로 입장했으면 FEMALE / MALE, 사진으로 AI 가 만들었으면 null */
	@Enumerated(EnumType.STRING)
	private CharacterPreset preset;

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

	private boolean hidden;

	@Column(updatable = false)
	private OffsetDateTime createdAt;

	/** 폴링(since)의 기준. 상태가 바뀔 때마다 갱신된다 */
	private OffsetDateTime updatedAt;

	public static GuestCharacter create(Long guestbookId, String deviceId, String name, String dialogue) {
		GuestCharacter c = new GuestCharacter();
		c.id = UUID.randomUUID();
		c.guestbookId = guestbookId;
		c.deviceId = deviceId;
		c.name = name;
		c.dialogue = dialogue;
		c.status = CharacterStatus.PENDING_CANDIDATES;
		return c;
	}

	/** 사진 없이 기본 캐릭터로 입장. AI 생성이 필요 없어 바로 완료 상태다 */
	public static GuestCharacter createWithPreset(Long guestbookId, String deviceId, String name, String dialogue,
			CharacterPreset preset) {
		GuestCharacter c = create(guestbookId, deviceId, name, dialogue);
		c.applyPreset(preset);
		return c;
	}

	void attachPhoto(String key) {
		photoKey = key;
	}

	void candidatesReady() {
		status = CharacterStatus.CHOOSING;
	}

	void spriteReady(String key, int columns, int rows) {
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

	public int retriesLeft() {
		return Math.max(0, MAX_RETRIES - retryCount);
	}

	/** AI 생성에 실패한 캐릭터를 기본 캐릭터로 바꿔 입장시킨다 */
	void replaceFailedWithPreset(CharacterPreset preset) {
		if (status != CharacterStatus.FAILED) {
			throw new IllegalStateException("실패한 캐릭터만 기본 캐릭터로 바꿀 수 있습니다: " + status);
		}
		applyPreset(preset);
	}

	private void applyPreset(CharacterPreset preset) {
		this.preset = preset;
		failureReason = null;
		imageKey = preset.imageKey();
		spriteReady(preset.spriteKey(), 4, 3);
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
