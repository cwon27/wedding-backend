package com.wedding.guestbook.admin;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.wedding.guestbook.generation.AiHealth;
import com.wedding.guestbook.guestbook.GuestbookInfo;
import com.wedding.guestbook.guestbook.GuestbookService;

import lombok.RequiredArgsConstructor;

/** 관리자 화면용. AdminTokenFilter 가 X-Admin-Token 헤더를 먼저 확인한다 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

	private final GuestbookService service;
	private final AiHealth aiHealth;

	/**
	 * @param aiProblem AI 를 쓸 수 없는 상태(크레딧 소진, API 키·권한 문제)면 안내 문구와 처음 알게 된 시각, 아니면 null.
	 *                  관리자 현황 맨 위에 빨간 경고로 띄운다
	 */
	public record AdminStatus(long characterCount, int maxCharacters, long galleryCount, int maxGalleryPhotos,
			AiHealth.Problem aiProblem) {
	}

	/** 캐릭터 수 / 상한, 갤러리 장수 / 상한, AI 경고 */
	@GetMapping("/status")
	public AdminStatus status() {
		GuestbookService.Status s = service.status();
		return new AdminStatus(s.characterCount(), s.maxCharacters(), s.galleryCount(), s.maxGalleryPhotos(),
				aiHealth.problem().orElse(null));
	}

	@GetMapping("/guestbook")
	public GuestbookInfo info() {
		return service.info();
	}

	@PutMapping("/guestbook")
	public GuestbookInfo updateInfo(@RequestBody GuestbookInfo info) {
		return service.updateInfo(info);
	}

	@GetMapping("/gallery")
	public List<GuestbookService.Photo> gallery() {
		return service.gallery();
	}

	@PostMapping(value = "/gallery", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public GuestbookService.Photo addPhoto(@RequestPart MultipartFile photo) {
		return service.addPhoto(photo);
	}

	/** 사진 순서 바꾸기: 보여 줄 순서대로 사진 id 목록 (지금 사진들과 정확히 같아야 한다) */
	@PutMapping("/gallery/order")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void reorderPhotos(@RequestBody GalleryOrderRequest request) {
		service.reorderPhotos(request.photoIds());
	}

	public record GalleryOrderRequest(List<Long> photoIds) {
	}

	@DeleteMapping("/gallery/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deletePhoto(@PathVariable long id) {
		service.deletePhoto(id);
	}
}
