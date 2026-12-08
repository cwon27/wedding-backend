package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.wedding.guestbook.device.DeviceId;
import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/characters")
@RequiredArgsConstructor
public class CharacterController {

	private final CharacterService service;
	private final GuestCharacterRepository characters;
	private final StorageService storage;

	public record ChooseRequest(long candidateId, String name, String dialogue) {
	}

	/**
	 * 하객 화면 폴링. since 가 없으면 전체, 있으면 그 이후 바뀐 캐릭터만 내려준다.
	 * 생성 중이거나 숨김 처리된 캐릭터도 내려서, 프론트가 상태를 보고 표시/제거한다.
	 */
	@GetMapping
	public CharacterResponse.SyncResponse list(@RequestParam(required = false) OffsetDateTime since) {
		Long guestbookId = service.guestbook().getId();
		List<GuestCharacter> changed = since == null
				? characters.findByGuestbookIdOrderByUpdatedAtAsc(guestbookId)
				: characters.findByGuestbookIdAndUpdatedAtGreaterThanEqualOrderByUpdatedAtAsc(guestbookId, since);

		OffsetDateTime cursor = changed.isEmpty() ? since : changed.getLast().getUpdatedAt();
		return new CharacterResponse.SyncResponse(
				changed.stream().map(c -> CharacterResponse.of(c, storage)).toList(),
				cursor == null ? null : cursor.toString());
	}

	/**
	 * 사진 → 후보 생성 대기열에 등록 (기기당 1개). 이름과 메시지는 후보를 고를 때 받는다.
	 * 동의 체크박스 값은 사진과 같은 multipart 로 받는다 (privacyConsent, overseasConsent 는 필수, portfolioConsent 는 선택). 빠지면 false
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public MyCharacterResponse create(@DeviceId String deviceId, @RequestPart MultipartFile photo,
			@RequestParam(defaultValue = "false") boolean privacyConsent,
			@RequestParam(defaultValue = "false") boolean overseasConsent,
			@RequestParam(defaultValue = "false") boolean portfolioConsent) {
		var consent = new CharacterService.Consent(privacyConsent, overseasConsent, portfolioConsent);
		return MyCharacterResponse.of(service.create(deviceId, photo, consent), service, storage);
	}

	/**
	 * 지금 새로 만들 수 있는지. 하객 화면이 만들기 창을 열기 전에 묻는다.
	 * busy: AI 작업 자리가 다 참 → "잠시 후" 안내 / full: 하객 인원(200명)이 다 참 → "더 만들 수 없어요" 안내
	 */
	public record CapacityResponse(boolean busy, boolean full) {
	}

	@GetMapping("/capacity")
	public CapacityResponse capacity() {
		return new CapacityResponse(service.busy(), service.full());
	}

	/** 내 캐릭터 진행 상태 (만들기 화면이 주기적으로 조회) */
	@GetMapping("/me")
	public MyCharacterResponse mine(@DeviceId String deviceId) {
		return MyCharacterResponse.of(service.mine(deviceId), service, storage);
	}

	/**
	 * 실패한 뒤 다시 만들기 (기기당 5번, GuestCharacter.MAX_RETRIES). photo 는 선택: 새 사진이면 그걸로, 없으면 남은 사진(또는 고른 후보)으로.
	 * 선택(/me/choose)처럼 "내 캐릭터에 하는 동작" 이라 /me 아래 동사로 둔다.
	 */
	@PostMapping(value = "/me/retry", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public MyCharacterResponse retry(@DeviceId String deviceId, @RequestPart(required = false) MultipartFile photo) {
		service.retry(deviceId, photo);
		return mine(deviceId);
	}

	/** 후보 선택 + 이름·메시지 입력 → 걷기 스프라이트시트 생성 대기열에 등록 */
	@PostMapping("/me/choose")
	public MyCharacterResponse choose(@DeviceId String deviceId, @RequestBody ChooseRequest request) {
		service.choose(deviceId, request.candidateId(), request.name(), request.dialogue());
		return mine(deviceId);
	}
}
