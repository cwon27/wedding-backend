package com.wedding.guestbook.admin;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.wedding.guestbook.character.CharacterResponse;
import com.wedding.guestbook.character.CharacterService;
import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;

/** 관리자: 하객 캐릭터 목록과 숨기기 (부적절한 이름·메시지, 같은 사람의 중복 캐릭터). AdminTokenFilter 가 먼저 토큰을 확인한다 */
@RestController
@RequestMapping("/api/admin/characters")
@RequiredArgsConstructor
public class AdminCharacterController {

	private final CharacterService service;
	private final StorageService storage;

	public record HiddenRequest(boolean hidden) {
	}

	/** 숨긴 것까지 전부, 최신순 */
	@GetMapping
	public List<CharacterResponse> list() {
		return service.allForAdmin().stream().map(c -> CharacterResponse.full(c, storage)).toList();
	}

	/** 숨기기 / 다시 보이기. 하객 화면은 10초 폴링으로 알아채고 정원에서 빼거나 다시 넣는다 */
	@PatchMapping("/{id}")
	public CharacterResponse setHidden(@PathVariable UUID id, @RequestBody HiddenRequest request) {
		return CharacterResponse.full(service.setHidden(id, request.hidden()), storage);
	}
}
