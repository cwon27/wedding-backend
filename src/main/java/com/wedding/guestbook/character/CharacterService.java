package com.wedding.guestbook.character;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.wedding.guestbook.common.ApiException;
import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.GenerationJob;
import com.wedding.guestbook.generation.GenerationJobRepository;
import com.wedding.guestbook.generation.GenerationWorker;
import com.wedding.guestbook.guestbook.Guestbook;
import com.wedding.guestbook.guestbook.GuestbookRepository;
import com.wedding.guestbook.storage.StorageService;


/**
 * 하객 캐릭터 만들기. 기기(쿠키)당 캐릭터 1개 규칙을 여기서 지킨다.
 *
 * <p>사진을 올리면 AI 가 후보 4장을 만들고 하객이 하나를 고른다 (대기열을 거쳐 수십 초).
 * 실패하면 이유에 따라 같은 사진 또는 다른 사진으로 다시 시도한다 (기기당 GuestCharacter.MAX_RETRIES 번).
 */
@Service
public class CharacterService {

	/** 하객 화면(@wedding/api 의 CHARACTER_*_MAX_LENGTH)과 같은 값. 이름표·말풍선에 한 줄 안팎으로 들어가는 길이 */
	static final int MAX_NAME_LENGTH = 10;
	static final int MAX_DIALOGUE_LENGTH = 50;
	private static final short CANDIDATE_ROUND = 0;
	private static final Map<String, String> PHOTO_EXTENSIONS = Map.of(
			"image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

	private final GuestbookRepository guestbooks;
	private final GuestCharacterRepository characters;
	private final CharacterCandidateRepository candidates;
	private final GenerationJobRepository jobs;
	private final StorageService storage;
	/** 새로 만들기가 열려 있나 (CHARACTER_CREATION=open). 다시 만들기·고르기는 이미 만든 기기만, 횟수 제한이 있어 막지 않는다 */
	private final boolean creationOpen;

	public CharacterService(GuestbookRepository guestbooks, GuestCharacterRepository characters,
			CharacterCandidateRepository candidates, GenerationJobRepository jobs, StorageService storage, AppProperties props) {
		this.guestbooks = guestbooks;
		this.characters = characters;
		this.candidates = candidates;
		this.jobs = jobs;
		this.storage = storage;
		this.creationOpen = creationOpen(props.characterCreation());
	}

	/** open | closed (비우면 closed). 그 밖의 값은 오타로 보고 서버를 시작하지 않는다 — 열린 줄 알았는데 닫혀 있거나 그 반대가 되지 않게 */
	private static boolean creationOpen(String value) {
		if (value == null || value.isBlank() || value.equals("closed")) {
			return false;
		}
		if (value.equals("open")) {
			return true;
		}
		throw new IllegalStateException("CHARACTER_CREATION 은 open 또는 closed 여야 한다: " + value);
	}

	/**
	 * AI 작업 자리가 다 찼는지 (대기 + 처리 중 ≥ GenerationWorker.CONCURRENCY).
	 * 하객 화면이 만들기 창을 열기 전에 묻고, 차 있으면 창 대신 "다른 하객이 먼저 만들고 있어요" 안내를 띄운다.
	 */
	public boolean busy() {
		return jobs.countActive() >= GenerationWorker.CONCURRENCY;
	}

	/**
	 * 하객 인원이 다 찼는지 (캐릭터 수 ≥ 방명록 최대 인원 200).
	 * 하객 화면이 만들기 창을 열기 전에 묻고, 차 있으면 창 대신 "더 만들 수 없어요" 안내를 띄운다. 새로 만들기 검사(GUESTBOOK_FULL)와 같은 기준이다
	 */
	public boolean full() {
		Guestbook guestbook = guestbook();
		return characters.countByGuestbookIdAndDeletedFalse(guestbook.getId()) >= guestbook.getMaxCharacters();
	}

	public Guestbook guestbook() {
		return guestbooks.findFirstByOrderByIdAsc()
				.orElseThrow(() -> ApiException.notFound("NO_GUESTBOOK", "방명록이 아직 준비되지 않았어요."));
	}

	/**
	 * 사진 고르기 화면의 동의 체크박스.
	 *
	 * @param privacy   [필수] 개인정보 수집·이용 (사진·이름·메시지)
	 * @param overseas  [필수] 국외 이전 (사진을 Google Gemini, 미국으로 보냄)
	 * @param portfolio [선택] 만든 캐릭터와 방명록 화면을 제작자 포트폴리오에 사용. 안 해도 캐릭터는 똑같이 만든다
	 */
	public record Consent(boolean privacy, boolean overseas, boolean portfolio) {
	}

	/** 사진으로 만들기 시작: 후보 생성 작업을 대기열에 넣고 바로 돌아온다. 이름과 메시지는 후보를 고를 때 받는다 */
	@Transactional
	public GuestCharacter create(String deviceId, MultipartFile photo, Consent consent) {
		// 하객 화면 버튼만 막으면 API 를 직접 불러 AI 비용을 쓸 수 있어서 서버도 막는다 (사진을 받기 전에)
		if (!creationOpen) {
			throw ApiException.conflict("CREATION_CLOSED", "지금은 캐릭터를 만들 수 없어요.");
		}
		// 화면이 체크박스로 먼저 막지만, 화면을 거치지 않은 요청도 있을 수 있어 서버가 한 번 더 확인한다 (사진을 저장하기 전에)
		if (!consent.privacy() || !consent.overseas()) {
			throw ApiException.badRequest("CONSENT_REQUIRED", "개인정보 수집·이용과 국외 이전에 동의해 주세요.");
		}
		Guestbook guestbook = checkCanCreate(deviceId);
		String extension = photoExtension(photo);

		GuestCharacter character = GuestCharacter.create(guestbook.getId(), deviceId);
		character.agree(consent.portfolio());
		String photoKey = StorageService.PRIVATE_PREFIX + "characters/%s/photo.%s".formatted(character.getId(), extension); // 원본 사진은 비공개
		storage.put(photoKey, bytes(photo), photo.getContentType());
		character.attachPhoto(photoKey);

		save(character);
		jobs.save(GenerationJob.queue(character.getId(), GenerationJob.Type.CANDIDATES));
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
		// AI 를 쓸 수 없어서(크레딧 소진 등) 실패했으면 하객 잘못이 아니라 횟수를 깎지도 검사하지도 않는다
		boolean free = character.getFailureReason() == FailureReason.AI_UNAVAILABLE;
		if (!free && character.retriesLeft() == 0) {
			// 하객 화면의 실패 화면 문구와 같게 (다 쓰면 화면이 버튼 대신 이 문구를 보여 준다)
			throw ApiException.conflict("NO_RETRIES_LEFT", "다시 만들기를 모두 사용했어요. 캐릭터 생성은 신랑·신부에게 문의해주세요.");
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
		int updated = free
				? characters.startRetryWithoutCount(id, to, OffsetDateTime.now())
				: characters.startRetry(id, to, GuestCharacter.MAX_RETRIES, OffsetDateTime.now());
		if (updated == 0) {
			throw ApiException.conflict("NOT_FAILED", "지금은 다시 만들 수 없어요.");
		}

		if (newPhoto) {
			// 다른 사진이면 이전 사진으로 만든 후보는 섞이면 안 되니 지우고 처음부터
			candidates.deleteRound(id, CANDIDATE_ROUND);
			String photoKey = StorageService.PRIVATE_PREFIX + "characters/%s/photo-%d.%s".formatted(id, System.currentTimeMillis(), extension);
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

	/** 후보를 고르면서 이름과 메시지를 함께 저장 (비속어는 하트로 바꿔서, ProfanityFilter) → 걷기 스프라이트시트 생성 대기열에 등록 */
	@Transactional
	public void choose(String deviceId, long candidateId, String name, String dialogue) {
		String validName = text(name, MAX_NAME_LENGTH, "NAME_REQUIRED", "이름을", "이름은");
		String validDialogue = text(dialogue, MAX_DIALOGUE_LENGTH, "DIALOGUE_REQUIRED", "축하 메시지를", "축하 메시지는");
		GuestCharacter character = mine(deviceId);
		CharacterCandidate candidate = candidates.findById(candidateId)
				.filter(c -> c.getCharacterId().equals(character.getId()))
				.orElseThrow(() -> ApiException.badRequest("INVALID_CANDIDATE", "선택한 캐릭터를 찾을 수 없어요."));

		// 조건부 UPDATE: "선택 중" 상태일 때 한 번만 성공한다 (버튼을 연타해도 스프라이트 작업이 하나만 생긴다)
		int updated = characters.choose(character.getId(), candidate.getImageKey(), ProfanityFilter.mask(validName), ProfanityFilter.mask(validDialogue),
				CharacterStatus.CHOOSING, CharacterStatus.PENDING_SPRITE, OffsetDateTime.now());
		if (updated == 0) {
			throw ApiException.conflict("NOT_CHOOSING", "이미 캐릭터를 골랐어요.");
		}
		jobs.save(GenerationJob.queue(character.getId(), GenerationJob.Type.SPRITE));
	}

	/**
	 * 지금까지 저장된 후보. 후보는 한 장씩 저장되므로 만드는 중(PENDING_CANDIDATES)에도 된 것부터 내려준다
	 * (하객 화면이 칸을 한 장씩 채운다). 고른 뒤에는 필요 없다.
	 */
	@Transactional(readOnly = true)
	public List<CharacterCandidate> currentCandidates(GuestCharacter character) {
		if (character.getStatus() != CharacterStatus.PENDING_CANDIDATES && character.getStatus() != CharacterStatus.CHOOSING) {
			return List.of();
		}
		return candidates.findByCharacterIdAndRoundOrderBySlot(character.getId(), CANDIDATE_ROUND);
	}

	/**
	 * 관리자: 캐릭터 삭제. 삭제 표시(deleted)만 켜서 정원·방명록 목록에서 뺀다 (다른 하객 화면도 since 폴링으로 10초 안에 뺀다).
	 * 이름·메시지·그림 파일은 그대로 둔다 — 나중에 복구해 달라고 하면 표시만 끄면 된다.
	 * 파일을 건드리지 않아서 만드는 중이어도 지울 수 있다. 기기는 그대로라 그 하객이 새로 만들 수는 없다 (완전 삭제하면 만들 수 있다).
	 */
	@Transactional
	public void delete(UUID characterId) {
		characters.findById(characterId)
				.orElseThrow(() -> ApiException.notFound("NO_CHARACTER", "캐릭터를 찾을 수 없어요."))
				.markDeleted();
	}

	/**
	 * 보관 기간이 끝나면(RetentionCleanup) 포트폴리오 활용에 동의하지 않은 캐릭터와 관리자가 삭제한 캐릭터의 이름·메시지·그림 파일을 지운다 (만드는 중인 것까지).
	 * 동의 문구: "포트폴리오 활용에 동의하지 않으면 캐릭터와 메시지는 2027년 5월 1일에 삭제돼요". 관리자가 삭제한 캐릭터는 동의했어도 다시 보일 일이 없어 같이 지운다.
	 * 포트폴리오에 동의했고 삭제되지 않은 캐릭터만 남긴다.
	 *
	 * @return 지울 파일 키. 파일은 부른 쪽이 DB 트랜잭션이 끝난 뒤 지운다 (롤백됐는데 파일만 지워지면 되돌릴 수 없다)
	 */
	@Transactional
	public List<String> purgeExpired() {
		List<String> files = new ArrayList<>();
		for (GuestCharacter character : characters.findPurgeTargets(guestbook().getId())) {
			files.addAll(purge(character));
		}
		return files;
	}

	/**
	 * 소프트 삭제: 캐릭터와 후보 행은 DELETE 하지 않고 남긴다. 파일 키를 모은 뒤(후보마다 AI 원본 "-source" 도)
	 * 후보의 그림 경로와 캐릭터의 이름·메시지·그림 경로를 비우고 삭제 표시를 켠다. 실제 파일은 부른 쪽이 지운다
	 */
	private List<String> purge(GuestCharacter character) {
		List<CharacterCandidate> saved = candidates.findByCharacterIdAndRoundOrderBySlot(character.getId(), CANDIDATE_ROUND);
		List<String> files = filesOf(character, saved);
		saved.forEach(CharacterCandidate::clearImage); // 트랜잭션 안이라 바뀐 값은 끝날 때 UPDATE 로 저장된다 (변경 감지)
		character.purge();
		return files;
	}

	/** 이 캐릭터의 파일 키 전부: 남은 사진, 고른 그림, 후보와 그 AI 원본, 걷기 시트 */
	private static List<String> filesOf(GuestCharacter character, List<CharacterCandidate> saved) {
		Set<String> files = new LinkedHashSet<>();
		addIfPresent(files, character.getPhotoKey());
		addIfPresent(files, character.getImageKey());
		for (CharacterCandidate candidate : saved) {
			if (candidate.getImageKey() != null) {
				files.add(candidate.getImageKey());
				files.add(CharacterGenerationProcessor.sourceKey(candidate.getImageKey()));
			}
		}
		addIfPresent(files, character.getSpriteKey());
		return List.copyOf(files);
	}

	/**
	 * 관리자: 완전 삭제. DB 기록을 DELETE 한다 (후보와 작업 기록은 외래키 on delete cascade 로 같이 지워진다). 되돌릴 수 없다.
	 * 실수를 막으려고 먼저 삭제(표시)한 캐릭터만 받는다. 기기 기록도 사라져서 그 하객은 새로 만들 수 있다.
	 *
	 * @return 지울 파일 키. 파일은 부른 쪽이 DB 트랜잭션이 끝난 뒤 지운다
	 */
	@Transactional
	public List<String> deletePermanently(UUID characterId) {
		GuestCharacter character = characters.findById(characterId)
				.orElseThrow(() -> ApiException.notFound("NO_CHARACTER", "캐릭터를 찾을 수 없어요."));
		if (!character.isDeleted()) {
			throw ApiException.conflict("NOT_DELETED", "먼저 하객 목록에서 삭제한 캐릭터만 완전히 지울 수 있어요.");
		}
		if (character.getStatus() == CharacterStatus.PENDING_CANDIDATES || character.getStatus() == CharacterStatus.PENDING_SPRITE) {
			// 지금 지우면 뒤늦게 만들어진 그림 파일이 주인 없이 저장소에 남는다
			throw ApiException.conflict("STILL_GENERATING", "아직 그림을 만드는 중이에요. 1~2분 뒤에 다시 시도해 주세요.");
		}
		List<String> files = filesOf(character,
				candidates.findByCharacterIdAndRoundOrderBySlot(characterId, CANDIDATE_ROUND));
		characters.delete(character);
		return files;
	}

	private static void addIfPresent(Set<String> files, String key) {
		if (key != null) {
			files.add(key);
		}
	}

	/** 관리자: 이 방명록의 캐릭터 (삭제한 것은 빼고, 최신순) */
	@Transactional(readOnly = true)
	public List<GuestCharacter> allForAdmin() {
		return characters.findByGuestbookIdOrderByCreatedAtDesc(guestbook().getId()).stream()
				.filter(c -> !c.isDeleted())
				.toList();
	}

	/**
	 * 관리자 목록에 보여 줄 그림. 고른 그림(imageKey)은 이름을 쓸 때 정해지므로, 그 전에는 이미 만들어진 후보 그림을 대신 쓴다.
	 * 아직 그림이 없으면 null. 하객용 목록에는 쓰지 않는다 — 이름을 쓰기 전의 캐릭터는 공개하지 않는다
	 */
	@Transactional(readOnly = true)
	public String imageForAdmin(GuestCharacter character) {
		if (character.getImageKey() != null) {
			return character.getImageKey();
		}
		return candidates.findByCharacterIdAndRoundOrderBySlot(character.getId(), CANDIDATE_ROUND).stream()
				.map(CharacterCandidate::getImageKey)
				.filter(java.util.Objects::nonNull) // 보관 기간이 끝나 비운 후보
				.findFirst()
				.orElse(null);
	}

	/** 관리자: 삭제한 캐릭터만 (최신순) */
	@Transactional(readOnly = true)
	public List<GuestCharacter> deletedForAdmin() {
		return characters.findByGuestbookIdOrderByCreatedAtDesc(guestbook().getId()).stream()
				.filter(GuestCharacter::isDeleted)
				.toList();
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
		if (characters.countByGuestbookIdAndDeletedFalse(guestbook.getId()) >= guestbook.getMaxCharacters()) {
			throw ApiException.conflict("GUESTBOOK_FULL", "방명록 인원이 가득 찼어요.");
		}
		// 창을 미리 열어 둔 사람이 그 사이 사진을 보내는 경우도 막는다 (사진을 저장하기 전이라 받아 두지도 않는다)
		if (busy()) {
			throw ApiException.conflict("GENERATION_BUSY", "다른 하객이 먼저 캐릭터를 만들고 있어요. 잠시 후 다시 시도해 주세요.");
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

	/**
	 * 앞뒤 공백을 뺀 글자 수로 검사한다. 비었으면 {requiredCode}, 길면 INVALID_TEXT.
	 * 조사(을/를, 은/는)는 말마다 달라서 부르는 쪽이 붙여서 준다.
	 */
	private static String text(String value, int maxLength, String requiredCode, String objectLabel, String topicLabel) {
		String trimmed = value == null ? "" : value.strip();
		if (trimmed.isEmpty()) {
			throw ApiException.badRequest(requiredCode, "%s 입력해 주세요.".formatted(objectLabel));
		}
		if (trimmed.length() > maxLength) {
			throw ApiException.badRequest("INVALID_TEXT", "%s %d자까지 쓸 수 있어요.".formatted(topicLabel, maxLength));
		}
		return trimmed;
	}

	private static String photoExtension(MultipartFile photo) {
		if (photo == null || photo.isEmpty()) {
			throw ApiException.badRequest("PHOTO_REQUIRED", "사진을 선택해 주세요.");
		}
		String extension = PHOTO_EXTENSIONS.get(photo.getContentType());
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
