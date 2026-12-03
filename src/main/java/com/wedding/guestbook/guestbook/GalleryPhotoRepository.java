package com.wedding.guestbook.guestbook;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GalleryPhotoRepository extends JpaRepository<GalleryPhoto, Long> {

	/** 관리자가 정한 순서대로 (같으면 올린 순서) */
	List<GalleryPhoto> findByGuestbookIdOrderByPositionAscIdAsc(Long guestbookId);

	/** 지금 마지막 자리 (사진이 없으면 0). 새 사진은 이 다음 자리에 붙는다 */
	@Query("select coalesce(max(p.position), 0) from GalleryPhoto p where p.guestbookId = :guestbookId")
	int maxPosition(Long guestbookId);

	long countByGuestbookId(Long guestbookId);
}
