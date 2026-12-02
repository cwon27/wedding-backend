package com.wedding.guestbook.guestbook;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 웨딩 갤러리 사진 1장 (관리자가 올린다) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GalleryPhoto {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private Long guestbookId;

	private String imageKey;

	@Column(insertable = false, updatable = false)
	private OffsetDateTime createdAt;

	GalleryPhoto(Long guestbookId, String imageKey) {
		this.guestbookId = guestbookId;
		this.imageKey = imageKey;
	}
}
