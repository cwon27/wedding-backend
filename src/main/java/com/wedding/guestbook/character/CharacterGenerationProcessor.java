package com.wedding.guestbook.character;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.AiUnavailableException;
import com.wedding.guestbook.generation.CandidateGenerator;
import com.wedding.guestbook.generation.ImagePostProcessor;
import com.wedding.guestbook.generation.WebpEncoder;
import com.wedding.guestbook.generation.PhotoRejectedException;
import com.wedding.guestbook.generation.SheetIssue;
import com.wedding.guestbook.generation.SpriteSheetGenerator;
import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 대기열 워커가 꺼낸 작업을 실제로 처리한다.
 * 이미지 생성(오래 걸림)은 트랜잭션 밖에서 하고, 결과 저장만 짧은 트랜잭션으로 묶는다.
 *
 * <p>돈 아끼기 규칙: 후보는 칸(slot)마다 따로 만들고 성공한 장은 바로 저장한다.
 * 재시도할 때는 저장되지 않은 칸만 다시 만든다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CharacterGenerationProcessor {

	/** 다시 만들기가 없어서 후보는 항상 한 회차(0)뿐이다 */
	private static final short ROUND = 0;
	private static final Map<String, String> MIME_TYPES = Map.of(
			"jpg", "image/jpeg", "png", "image/png", "webp", "image/webp");

	private final GuestCharacterRepository characters;
	private final CharacterCandidateRepository candidates;
	private final CandidateGenerator candidateGenerator;
	private final SpriteSheetGenerator spriteSheetGenerator;
	private final ImagePostProcessor postProcessor;
	private final StorageService storage;
	private final TransactionTemplate tx;
	private final ExecutorService generationExecutor;
	private final AppProperties props;

	/**
	 * 사진 → 빠진 칸의 후보를 동시에 만들어 한 장씩 저장 → 다 모이면 CHOOSING.
	 *
	 * @throws PhotoRejectedException 후보가 한 장도 없는데 AI 가 모두 거절한 경우 (워커가 재시도하지 않음)
	 * @throws IllegalStateException  일시적 오류로 빠진 칸이 남은 경우 (워커가 재시도, 성공한 장은 이미 저장됨)
	 */
	public void generateCandidates(UUID characterId) {
		GuestCharacter character = load(characterId);
		Set<Integer> done = savedSlots(characterId);
		List<Integer> missing = IntStream.range(0, props.generation().candidateCount())
				.filter(slot -> !done.contains(slot))
				.boxed()
				.toList();

		List<RuntimeException> failures = new ArrayList<>();
		if (!missing.isEmpty()) {
			String photoKey = character.getPhotoKey();
			byte[] photo = storage.get(photoKey);
			String mimeType = mimeTypeOf(photoKey);

			// 빠진 칸을 동시에 만든다. 칸마다 성공하는 즉시 저장해서, 다른 칸이 실패해도 돈 들인 장은 남는다
			List<CompletableFuture<Void>> calls = missing.stream()
					.map(slot -> CompletableFuture.runAsync(
							() -> createCandidate(characterId, slot, photo, mimeType), generationExecutor))
					.toList();
			for (CompletableFuture<Void> call : calls) {
				try {
					call.join();
				}
				catch (CompletionException e) {
					failures.add(e.getCause() instanceof RuntimeException cause ? cause : e);
				}
			}
		}

		// AI 를 쓸 수 없으면(크레딧 소진 등) 그대로 알린다 — 일반 실패로 감싸면 워커가 알아보지 못하고 재시도한다
		for (RuntimeException failure : failures) {
			if (failure instanceof AiUnavailableException unavailable) {
				throw unavailable;
			}
		}

		int saved = done.size() + missing.size() - failures.size();
		boolean allRejected = !failures.isEmpty() && failures.stream().allMatch(PhotoRejectedException.class::isInstance);

		if (failures.isEmpty() || (allRejected && saved > 0)) {
			// 다 모였거나, 빠진 칸은 거절이라 다시 해도 안 되는 경우 → 있는 후보로 고르게 한다
			candidatesReady(characterId);
			return;
		}
		if (allRejected) {
			throw new PhotoRejectedException("후보 %d장 모두 거절: %s".formatted(failures.size(), failures.getFirst().getMessage()));
		}
		throw new IllegalStateException("후보 %d장 중 %d장 실패 (성공한 %d장은 저장됨): %s".formatted(
				props.generation().candidateCount(), failures.size(), saved, failures.getFirst().getMessage()),
				failures.getFirst());
	}

	/**
	 * 선택한 캐릭터 → 걷기 포즈 6개 → 12칸 걷기 시트 저장 → 상태 COMPLETE.
	 * AI 에는 192px 로 줄이기 전의 후보 원본을 보낸다 (줄인 그림을 보내면 도트가 흐려서 결과도 흐렸다).
	 * 원본이 없는 예전 캐릭터는 후보 그림을 보낸다.
	 */
	public void generateSpriteSheet(UUID characterId) {
		GuestCharacter character = load(characterId);
		byte[] candidate = storage.get(character.getImageKey());
		byte[] source = sourceOf(character.getImageKey());
		byte[] poses = spriteSheetGenerator.generateSpriteSheet(source != null ? source : candidate);
		byte[] sheet = postProcessor.spriteSheet(poses, candidate);

		List<SheetIssue> issues = checkSheet(characterId, sheet, candidate);

		String key = "characters/%s/sprite-%s.webp".formatted(characterId, uniqueSuffix());
		storage.put(key, WebpEncoder.lossless(sheet), WebpEncoder.MIME_TYPE);
		String previous = tx.execute(status -> {
			GuestCharacter saved = load(characterId);
			String old = saved.getSpriteKey();
			saved.spriteReady(key, ImagePostProcessor.SPRITE_COLUMNS, ImagePostProcessor.SPRITE_ROWS, issues);
			return old;
		});
		// 만들 때마다 새 이름이라 예전 시트는 따로 지운다 (DB 가 새 키를 가리킨 뒤에)
		if (previous != null && !previous.equals(key)) {
			deleteFile(previous);
		}
	}

	/** 정지 그림과 비교해 다른 점을 관리자 화면에 알린다. 다시 만들지는 않는다. 검사가 실패해도 하객의 입장은 막지 않는다 */
	private List<SheetIssue> checkSheet(UUID characterId, byte[] sheet, byte[] candidate) {
		try {
			List<SheetIssue> issues = postProcessor.checkSheet(sheet, candidate);
			if (!issues.isEmpty()) {
				log.warn("걷기 시트 확인 필요 character={} {}", characterId, issues);
			}
			return issues;
		}
		catch (RuntimeException e) {
			log.warn("걷기 시트 검사를 하지 못했다 character={} {}", characterId, e.toString());
			return List.of();
		}
	}

	/**
	 * 파일 이름에 붙이는 무작위 8글자. 같은 주소의 내용이 절대 바뀌지 않게 해서 CDN·브라우저가 오래 보관해도
	 * 예전 그림이 나오지 않는다 (R2StorageService.LONG_CACHE)
	 */
	private static String uniqueSuffix() {
		return UUID.randomUUID().toString().substring(0, 8);
	}

	/**
	 * 워커가 작업을 포기했을 때 (재시도를 다 썼거나 사진 거절).
	 * 후보 단계인데 한 장이라도 저장돼 있으면 실패 대신 그걸로 고르게 한다 — 돈 들인 결과를 버리지 않는다.
	 */
	public void giveUp(UUID characterId, FailureReason reason) {
		String photoToDelete = tx.execute(status -> {
			GuestCharacter character = characters.findById(characterId).orElse(null);
			if (character == null) {
				return null;
			}
			if (character.getStatus() == CharacterStatus.PENDING_CANDIDATES && !savedSlots(characterId).isEmpty()) {
				character.candidatesReady();
				return character.detachPhoto();
			}
			character.generationFailed(reason);
			// 거절된 사진은 다시 쓸 일이 없다. 일시적 오류면 같은 사진으로 다시 시도할 수 있게 남긴다
			return reason == FailureReason.PHOTO_REJECTED ? character.detachPhoto() : null;
		});
		deleteFile(photoToDelete);
	}

	/**
	 * 후보 1장: AI → 후처리 → 머리 비율·얼굴 방향 검사 → 저장.
	 * 머리가 작고 몸이 길거나(전신 셀카에서 사진 비율을 따라감) 머리가 너무 큰 후보, 오른쪽을 보는 후보는 한 번만 다시 만든다.
	 * 다시 만들어도 틀리면 나은 쪽을 쓴다 — 칸마다 최대 2장이라 비용 상한이 정해져 있고,
	 * 다시 만들다 실패하면 처음 것을 버리지 않는다. 하객이 고를 수 없으니(1장) 이 검사가 품질의 마지막 문이다.
	 *
	 * <p>방향: 몸통 템플릿은 왼쪽을 보는데 사진 속 사람이 오른쪽을 보면 얼굴·몸은 사진대로 오른쪽, 발만 템플릿대로 왼쪽으로
	 * 그린 일이 있다 (2026-12-10 운영). 그래서 다시 만들 때는 사진을 좌우로 뒤집어 보낸다 — 사람도 왼쪽을 보게 되어 템플릿과 맞는다.
	 */
	private void createCandidate(UUID characterId, int slot, byte[] photo, String mimeType) {
		byte[] source = candidateGenerator.generateCandidate(photo, mimeType, slot);
		byte[] image = postProcessor.candidate(source);
		double ratio = postProcessor.headRatio(image);
		boolean facesRight = postProcessor.facesRight(image);
		if (facesRight || !ImagePostProcessor.headRatioOk(ratio)) {
			try {
				byte[] retrySource = facesRight ? generateFromMirroredPhoto(photo, mimeType, slot)
						: candidateGenerator.generateCandidate(photo, mimeType, slot);
				byte[] retryImage = postProcessor.candidate(retrySource);
				boolean retryFacesRight = postProcessor.facesRight(retryImage);
				// 방향이 맞는 쪽이 먼저, 방향이 같으면 머리 비율이 목표에 가까운 쪽
				boolean retryIsBetter = retryFacesRight == facesRight
						? offTarget(postProcessor.headRatio(retryImage)) < offTarget(ratio)
						: !retryFacesRight;
				if (retryIsBetter) {
					source = retrySource;
					image = retryImage;
					facesRight = retryFacesRight;
				}
			}
			catch (RuntimeException e) {
				// 다시 만들기가 실패해도 처음 것은 이미 돈을 들였으니 그대로 쓴다
			}
		}
		if (facesRight) {
			// 두 번 다 오른쪽이면 통째로 뒤집는다. 걷기 시트는 얼굴과 몸이 왼쪽을 본다고 보고 만든다
			source = postProcessor.mirrored(source);
			image = postProcessor.mirrored(image);
		}
		String key = "characters/%s/candidates/%d-%d-%s.webp".formatted(characterId, ROUND, slot, uniqueSuffix());
		storage.put(key, WebpEncoder.lossless(image), WebpEncoder.MIME_TYPE);
		// 걷기 시트를 만들 때 쓸 AI 원본 (1024px). 개인 사진이 아니라 AI 가 그린 캐릭터라 원본 사진처럼 지울 필요는 없다
		storage.put(sourceKey(key), source, "application/octet-stream");
		tx.executeWithoutResult(status -> candidates.save(new CharacterCandidate(characterId, ROUND, slot, key)));
	}

	private byte[] generateFromMirroredPhoto(byte[] photo, String mimeType, int slot) {
		byte[] mirrored;
		try {
			mirrored = postProcessor.mirrored(photo);
		}
		catch (RuntimeException e) {
			return candidateGenerator.generateCandidate(photo, mimeType, slot); // 못 읽는 사진이면 그대로 한 번 더
		}
		return candidateGenerator.generateCandidate(mirrored, "image/png", slot);
	}

	private static double offTarget(double ratio) {
		return Math.abs(ratio - ImagePostProcessor.TARGET_HEAD_RATIO);
	}

	/**
	 * 후보 그림 키 → 그 후보의 AI 원본 키. DB 에 칸을 늘리지 않으려고 이름 규칙(확장자 → "-source")으로 찾는다.
	 * 확장자와 상관없이 떼어 낸다 — 후보는 지금 .webp 지만 WebP 전에 만든 후보는 .png 다.
	 * 원본은 화면에 보여 줄 일이 없어 비공개("private/")에 둔다
	 */
	static String sourceKey(String candidateKey) {
		int dot = candidateKey.lastIndexOf('.');
		int slash = candidateKey.lastIndexOf('/');
		String base = dot > slash ? candidateKey.substring(0, dot) : candidateKey;
		return StorageService.PRIVATE_PREFIX + base + "-source";
	}

	/** 원본이 없으면(이 기능 전에 만든 후보) null */
	private byte[] sourceOf(String candidateKey) {
		try {
			return storage.get(sourceKey(candidateKey));
		}
		catch (RuntimeException e) {
			return null;
		}
	}

	/** 후보가 준비됨 → CHOOSING. 원본 사진은 더 필요 없어서 지운다 (스프라이트는 고른 후보로 만든다) */
	private void candidatesReady(UUID characterId) {
		String photoKey = tx.execute(status -> {
			GuestCharacter character = load(characterId);
			character.candidatesReady();
			return character.detachPhoto();
		});
		deleteFile(photoKey);
	}

	private Set<Integer> savedSlots(UUID characterId) {
		return candidates.findByCharacterIdAndRoundOrderBySlot(characterId, ROUND).stream()
				.map(c -> (int) c.getSlot())
				.collect(Collectors.toSet());
	}

	private void deleteFile(String key) {
		if (key != null) {
			storage.delete(key);
		}
	}

	/** 저장할 때 붙인 확장자(characters/{id}/photo.jpg)로 사진 형식을 알아낸다 */
	private static String mimeTypeOf(String key) {
		String extension = key.substring(key.lastIndexOf('.') + 1);
		return MIME_TYPES.getOrDefault(extension, "image/jpeg");
	}

	private GuestCharacter load(UUID characterId) {
		return characters.findById(characterId)
				.orElseThrow(() -> new IllegalStateException("캐릭터가 없습니다: " + characterId));
	}
}
