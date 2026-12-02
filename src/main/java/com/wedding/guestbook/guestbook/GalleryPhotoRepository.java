package com.wedding.guestbook.guestbook;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GalleryPhotoRepository extends JpaRepository<GalleryPhoto, Long> {

	/** 올린 순서대로 */
	List<GalleryPhoto> findByGuestbookIdOrderByIdAsc(Long guestbookId);

	long countByGuestbookId(Long guestbookId);
}
