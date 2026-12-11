package com.wedding.guestbook.admin;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.wedding.guestbook.character.AdminCharacterResponse;
import com.wedding.guestbook.character.CharacterService;
import com.wedding.guestbook.character.GuestCharacter;
import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;

/** 관리자: 하객 캐릭터 목록과 숨기기 (부적절한 이름·메시지, 같은 사람의 중복 캐릭터). AdminTokenFilter 가 먼저 토큰을 확인한다 */
@RestController
@RequestMapping("/api/admin/characters")
@RequiredArgsConstructor
public class AdminCharacterController {

	private final CharacterService service;
	private final StorageService storage;

	/** 삭제한 것은 빼고, 최신순 */
	@GetMapping
	public List<AdminCharacterResponse> list() {
		return service.allForAdmin().stream().map(this::response).toList();
	}

	/** 삭제한 것만, 최신순 */
	@GetMapping("/deleted")
	public List<AdminCharacterResponse> deleted() {
		return service.deletedForAdmin().stream().map(this::response).toList();
	}

	/**
	 * 삭제: 정원·방명록 목록에서 뺀다 (하객의 삭제 요청, 부적절한 캐릭터). 이름·메시지·그림은 남겨 두어 나중에 복구할 수 있다.
	 * 하객 화면은 10초 폴링으로 알아채고 정원에서 뺀다
	 */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		service.delete(id);
	}

	/** 완전 삭제: 이미 삭제한 캐릭터의 DB 기록과 그림 파일을 지운다. 되돌릴 수 없다 */
	@DeleteMapping("/{id}/permanent")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deletePermanently(@PathVariable UUID id) {
		// 파일은 DB 트랜잭션(deletePermanently)이 끝난 뒤에 지운다 (롤백됐는데 파일만 지워지면 되돌릴 수 없다)
		service.deletePermanently(id).forEach(storage::delete);
	}

	private AdminCharacterResponse response(GuestCharacter character) {
		return AdminCharacterResponse.of(character, service.imageForAdmin(character), storage);
	}
}
