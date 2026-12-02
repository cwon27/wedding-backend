package com.wedding.guestbook.guestbook;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** 하객 화면용: 예식 정보와 웨딩 갤러리 (읽기만) */
@RestController
@RequiredArgsConstructor
public class GuestbookController {

	private final GuestbookService service;

	@GetMapping("/api/guestbook")
	public GuestbookInfo info() {
		return service.info();
	}

	@GetMapping("/api/gallery")
	public List<GuestbookService.Photo> gallery() {
		return service.gallery();
	}
}
