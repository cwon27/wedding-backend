package com.wedding.guestbook.character;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.wedding.guestbook.common.ApiException;
import com.wedding.guestbook.generation.GenerationJob;
import com.wedding.guestbook.generation.GenerationJobRepository;
import com.wedding.guestbook.guestbook.Guestbook;
import com.wedding.guestbook.guestbook.GuestbookRepository;
import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;

/**
 * 하객 캐릭터 만들기. 기기(쿠키)당 캐릭터 1개 규칙을 여기서 지킨다.
 *
 * <p>두 가지 방법이 있다.
 * <ul>
 *   <li>사진: AI 가 후보 4장을 만들고 하객이 하나를 고른다 (대기열을 거쳐 수십 초)</li>
 *   <li>기본 캐릭터(여자/남자): AI 없이 바로 입장. AI 생성이 실패했을 때의 대안이기도 하다</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class CharacterService {

	private static final int MAX_NAME_LENGTH = 20;
	private static final int MAX_DIALOGUE_LENGTH = 100;
	private static final short CANDIDATE_ROUND = 0;
	private static final Map<String, String> PHOTO_EXTENSIONS = Map.of(
			"image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

	private final GuestbookRepository guestbooks;
	private final GuestCharacterRepository characters;
	private final CharacterCandidateRepository candidates;
	private final GenerationJobRepository jobs;
	private final StorageService storage;

	public Guestbook guestbook() {
		return guestbooks.findFirstByOrderByIdAsc()
				.orElseThrow(() -> ApiException.notFound("NO_GUESTBOOK", "방명록이 아직 준비되지 않았어요."));
	}

	/** 사진으로 만들기: 후보 생성 작업을 대기열에 넣고 바로 돌아온다 */
	@Transactional
	public GuestCharacter create(String deviceId, String name, String dialogue, MultipartFile photo) {
		Guestbook guestbook = checkCanCreate(deviceId);
		String extension = photoExtension(photo);

		GuestCharacter character = GuestCharacter.create(
				guestbook.getId(), deviceId, text(name, "이름", MAX_NAME_LENGTH), text(dialogue, "축하 메시지", MAX_DIALOGUE_LENGTH));
		String photoKey = "characters/%s/photo.%s".formatted(character.getId(), extension);
		storage.put(photoKey, bytes(photo), photo.getContentType());
		character.attachPhoto(photoKey);

		save(character);
		jobs.save(GenerationJob.queue(character.getId(), GenerationJob.Type.CANDIDATES));
		return character;
	}

	/** 기본 캐릭터로 만들기: AI 없이 바로 완료 */
	@Transactional
	public GuestCharacter createWithPreset(String deviceId, String name, String dialogue, CharacterPreset preset) {
		Guestbook guestbook = checkCanCreate(deviceId);
		GuestCharacter character = GuestCharacter.createWithPreset(guestbook.getId(), deviceId,
				text(name, "이름", MAX_NAME_LENGTH), text(dialogue, "축하 메시지", MAX_DIALOGUE_LENGTH), preset);
		save(character);
		return character;
	}

	/** AI 생성이 실패한 하객이 기본 캐릭터로 입장 (이름과 메시지는 처음 입력한 그대로) */
	@Transactional
	public GuestCharacter replaceFailedWithPreset(String deviceId, CharacterPreset preset) {
		GuestCharacter character = mine(deviceId);
		if (character.getStatus() != CharacterStatus.FAILED) {
			throw ApiException.conflict("NOT_FAILED", "지금은 기본 캐릭터로 바꿀 수 없어요.");
		}
		character.replaceFailedWithPreset(preset); // 트랜잭션이 끝나면 변경 감지로 저장된다
		deleteFile(character.detachPhoto());       // 다시 만들 일이 없으니 원본 사진도 지운다
		return character;
	}

	/**
	 * 실패한 뒤 다시 만들기 (기기당 MAX_RETRIES 번).
	 * <ul>
	 *   <li>후보 단계 실패: 새 사진이 있으면 그 사진으로 처음부터, 없으면 남아 있는 사진으로 빠진 후보만 다시 만든다.
	 *       사진 거절(PHOTO_REJECTED)이면 같은 사진은 소용없어서 새 사진이 필요하다.</li>
	 *   <li>걷기 시트 단계 실패: 고른 후보가 있으니 걷기 시트만 다시 만든다 (사진은 쓰지 않는다).</li>
	 * </ul>
	 */
	@Transactional
	public void retry(String deviceId, MultipartFile photo) {
		GuestCharacter character = mine(deviceId);
		if (character.getStatus() != CharacterStatus.FAILED) {
			throw ApiException.conflict("NOT_FAILED", "지금은 다시 만들 수 없어요.");
		}
		if (character.retriesLeft() == 0) {
			throw ApiException.conflict("NO_RETRIES_LEFT", "다시 만들기는 %d번까지 할 수 있어요. 기본 캐릭터로 입장해 주세요."
					.formatted(GuestCharacter.MAX_RETRIES));
		}

		boolean spriteStage = character.getImageKey() != null; // 후보를 이미 골랐다
		boolean newPhoto = !spriteStage && photo != null && !photo.isEmpty();
		String extension = newPhoto ? photoExtension(photo) : null;
		if (!spriteStage && !newPhoto && character.getPhotoKey() == null) {
			throw ApiException.badRequest("PHOTO_REQUIRED", "얼굴이 잘 보이는 다른 사진을 올려 주세요.");
		}

		UUID id = character.getId();
		String oldPhotoKey = character.getPhotoKey();
		CharacterStatus to = spriteStage ? CharacterStatus.PENDING_SPRITE : CharacterStatus.PENDING_CANDIDATES;
		// 조건부 UPDATE: 연타해도 한 번만 성공한다
		if (characters.startRetry(id, to, GuestCharacter.MAX_RETRIES, OffsetDateTime.now()) == 0) {
			throw ApiException.conflict("NOT_FAILED", "지금은 다시 만들 수 없어요.");
		}

		if (newPhoto) {
			// 다른 사진이면 이전 사진으로 만든 후보는 섞이면 안 되니 지우고 처음부터
			candidates.deleteRound(id, CANDIDATE_ROUND);
			String photoKey = "characters/%s/photo-%d.%s".formatted(id, System.currentTimeMillis(), extension);
			storage.put(photoKey, bytes(photo), photo.getContentType());
			load(id).attachPhoto(photoKey);
			if (oldPhotoKey != null && !oldPhotoKey.equals(photoKey)) {
				deleteFile(oldPhotoKey);
			}
		}
		jobs.save(GenerationJob.queue(id, spriteStage ? GenerationJob.Type.SPRITE : GenerationJob.Type.CANDIDATES));
	}

	@Transactional(readOnly = true)
	public GuestCharacter mine(String deviceId) {
		return characters.findByGuestbookIdAndDeviceId(guestbook().getId(), deviceId)
				.orElseThrow(() -> ApiException.notFound("NO_CHARACTER", "아직 만든 캐릭터가 없어요."));
	}

	@Transactional
	public void choose(String deviceId, long candidateId) {
		GuestCharacter character = mine(deviceId);
		CharacterCandidate candidate = candidates.findById(candidateId)
				.filter(c -> c.getCharacterId().equals(character.getId()))
				.orElseThrow(() -> ApiException.badRequest("INVALID_CANDIDATE", "선택한 캐릭터를 찾을 수 없어요."));

		// 조건부 UPDATE: "선택 중" 상태일 때 한 번만 성공한다 (버튼을 연타해도 스프라이트 작업이 하나만 생긴다)
		int updated = characters.choose(character.getId(), candidate.getImageKey(),
				CharacterStatus.CHOOSING, CharacterStatus.PENDING_SPRITE, OffsetDateTime.now());
		if (updated == 0) {
			throw ApiException.conflict("NOT_CHOOSING", "이미 캐릭터를 골랐어요.");
		}
		jobs.save(GenerationJob.queue(character.getId(), GenerationJob.Type.SPRITE));
	}

	/** 후보 4장 (선택 중일 때만) */
	@Transactional(readOnly = true)
	public List<CharacterCandidate> currentCandidates(GuestCharacter character) {
		if (character.getStatus() != CharacterStatus.CHOOSING) {
			return List.of();
		}
		return candidates.findByCharacterIdAndRoundOrderBySlot(character.getId(), CANDIDATE_ROUND);
	}

	/** 대기 순번. 대기 중이면 1부터, 생성 중이면 0, 그 외는 null */
	@Transactional(readOnly = true)
	public Long queuePosition(GuestCharacter character) {
		return jobs.findFirstByCharacterIdOrderByIdDesc(character.getId())
				.map(job -> switch (job.getStatus()) {
					case QUEUED -> jobs.countQueuedBefore(job.getId()) + 1;
					case RUNNING -> 0L;
					default -> null;
				})
				.orElse(null);
	}

	/** 방명록이 열려 있고, 이 기기는 아직 안 만들었고, 인원이 남았는지 */
	private Guestbook checkCanCreate(String deviceId) {
		Guestbook guestbook = guestbook();
		if (guestbook.getStatus() == Guestbook.Status.READ_ONLY) {
			throw ApiException.conflict("GUESTBOOK_CLOSED", "방명록 작성이 마감됐어요.");
		}
		if (characters.findByGuestbookIdAndDeviceId(guestbook.getId(), deviceId).isPresent()) {
			throw ApiException.conflict("ALREADY_CREATED", "이 기기에서는 이미 캐릭터를 만들었어요.");
		}
		if (characters.countByGuestbookId(guestbook.getId()) >= guestbook.getMaxCharacters()) {
			throw ApiException.conflict("GUESTBOOK_FULL", "방명록 인원이 가득 찼어요.");
		}
		return guestbook;
	}

	private GuestCharacter load(UUID id) {
		return characters.findById(id).orElseThrow(() -> ApiException.notFound("NO_CHARACTER", "아직 만든 캐릭터가 없어요."));
	}

	private void deleteFile(String key) {
		if (key != null) {
			storage.delete(key);
		}
	}

	private void save(GuestCharacter character) {
		try {
			characters.saveAndFlush(character);
		}
		catch (DataIntegrityViolationException e) {
			// 같은 기기에서 거의 동시에 두 번 보낸 경우: (방명록, 기기) unique 제약이 막아준다
			throw ApiException.conflict("ALREADY_CREATED", "이 기기에서는 이미 캐릭터를 만들었어요.");
		}
	}

	private static String text(String value, String label, int maxLength) {
		String trimmed = value == null ? "" : value.strip();
		if (trimmed.isEmpty() || trimmed.length() > maxLength) {
			throw ApiException.badRequest("INVALID_TEXT", "%s은(는) 1~%d자로 적어 주세요.".formatted(label, maxLength));
		}
		return trimmed;
	}

	private static String photoExtension(MultipartFile photo) {
		String extension = photo == null || photo.isEmpty() ? null : PHOTO_EXTENSIONS.get(photo.getContentType());
		if (extension == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHOTO", "JPG, PNG, WEBP 사진만 올릴 수 있어요.");
		}
		return extension;
	}

	private static byte[] bytes(MultipartFile file) {
		try {
			return file.getBytes();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
