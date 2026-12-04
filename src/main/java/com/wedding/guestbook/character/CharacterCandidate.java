package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 후보 이미지 1장 (사진 1장당 slot 0~3 네 장). 다시 만들기를 없애서 round 는 항상 0 이다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CharacterCandidate {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private UUID characterId;

	private short round;

	private short slot;

	private String imageKey;

	@Column(insertable = false, updatable = false)
	private OffsetDateTime createdAt;

	public CharacterCandidate(UUID characterId, int round, int slot, String imageKey) {
		this.characterId = characterId;
		this.round = (short) round;
		this.slot = (short) slot;
		this.imageKey = imageKey;
	}

	/** 보관 기간이 끝나 그림 파일을 지웠을 때: 행은 남기고(소프트 삭제) 그림 경로만 비운다 */
	void clearImage() {
		imageKey = null;
	}
}
