package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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

	public record ChooseRequest(long candidateId) {
	}

	public record PresetRequest(String preset) {
	}

	public record PresetCreateRequest(String name, String dialogue, String preset) {
	}

	public record PresetResponse(String id, String label, String imageUrl) {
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

	/** 사진 + 이름 + 대사 → 후보 생성 대기열에 등록 (기기당 1개) */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public MyCharacterResponse create(@DeviceId String deviceId,
			@RequestParam String name,
			@RequestParam String dialogue,
			@RequestPart MultipartFile photo) {
		return MyCharacterResponse.of(service.create(deviceId, name, dialogue, photo), service, storage);
	}

	/** 내 캐릭터 진행 상태 (만들기 화면이 주기적으로 조회) */
	@GetMapping("/me")
	public MyCharacterResponse mine(@DeviceId String deviceId) {
		return MyCharacterResponse.of(service.mine(deviceId), service, storage);
	}

	/** 기본 캐릭터 목록 (만들기 창에서 사진 대신 고를 수 있다) */
	@GetMapping("/presets")
	public List<PresetResponse> presets() {
		return Arrays.stream(CharacterPreset.values())
				.map(p -> new PresetResponse(p.id(), p.label(), storage.publicUrl(p.imageKey())))
				.toList();
	}

	/**
	 * 사진 없이 기본 캐릭터로 입장 (기기당 1개, AI 없이 바로 완료).
	 * 사진으로 만들기와 같은 POST /api/characters 이고, 본문 형식(JSON / multipart)으로 구분한다.
	 */
	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public MyCharacterResponse createWithPreset(@DeviceId String deviceId, @RequestBody PresetCreateRequest request) {
		GuestCharacter character = service.createWithPreset(deviceId, request.name(), request.dialogue(),
				CharacterPreset.from(request.preset()));
		return MyCharacterResponse.of(character, service, storage);
	}

	/**
	 * AI 생성에 실패했을 때 기본 캐릭터로 입장.
	 * 캐릭터 하나에 기본 캐릭터는 하나뿐이라 "내 캐릭터의 preset 을 이 값으로 정한다" 는 뜻의 PUT 단수 경로다.
	 */
	@PutMapping("/me/preset")
	public MyCharacterResponse replaceFailedWithPreset(@DeviceId String deviceId, @RequestBody PresetRequest request) {
		service.replaceFailedWithPreset(deviceId, CharacterPreset.from(request.preset()));
		return mine(deviceId);
	}

	/**
	 * 실패한 뒤 다시 만들기 (기기당 2번). photo 는 선택: 새 사진이면 그걸로, 없으면 남은 사진(또는 고른 후보)으로.
	 * 선택(/me/choose)처럼 "내 캐릭터에 하는 동작" 이라 /me 아래 동사로 둔다.
	 */
	@PostMapping(value = "/me/retry", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public MyCharacterResponse retry(@DeviceId String deviceId, @RequestPart(required = false) MultipartFile photo) {
		service.retry(deviceId, photo);
		return mine(deviceId);
	}

	/** 후보 선택 → 걷기 스프라이트시트 생성 대기열에 등록 */
	@PostMapping("/me/choose")
	public MyCharacterResponse choose(@DeviceId String deviceId, @RequestBody ChooseRequest request) {
		service.choose(deviceId, request.candidateId());
		return mine(deviceId);
	}
}
