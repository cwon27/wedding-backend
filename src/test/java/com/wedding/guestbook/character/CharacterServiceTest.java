package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import com.wedding.guestbook.common.ApiException;
import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.GenerationJob;
import com.wedding.guestbook.generation.GenerationJobRepository;
import com.wedding.guestbook.guestbook.Guestbook;
import com.wedding.guestbook.guestbook.GuestbookRepository;
import com.wedding.guestbook.storage.StorageService;

/**
 * 만들기 순서 (예시 방명록과 같은 흐름): 사진 → 후보가 한 장씩 채워짐 → 고르면서 이름·메시지 입력 → 걷기 준비.
 */
class CharacterServiceTest {

	private static final String DEVICE = "device-1";
	/** 필수 동의(개인정보 수집·이용, 국외 이전)만 한 하객 */
	private static final CharacterService.Consent AGREED = new CharacterService.Consent(true, true, false);

	private final GuestbookRepository guestbooks = mock(GuestbookRepository.class);
	private final GuestCharacterRepository characters = mock(GuestCharacterRepository.class);
	private final CharacterCandidateRepository candidates = mock(CharacterCandidateRepository.class);
	private final GenerationJobRepository jobs = mock(GenerationJobRepository.class);
	private final StorageService storage = mock(StorageService.class);
	private final CharacterService service = service("open");

	/** creation: .env 의 CHARACTER_CREATION 값 (null = 넣지 않음) */
	private CharacterService service(String creation) {
		AppProperties props = new AppProperties(null, null, null, null, null, null, creation);
		return new CharacterService(guestbooks, characters, candidates, jobs, storage, props);
	}

	@BeforeEach
	void setUp() {
		Guestbook guestbook = mock(Guestbook.class);
		when(guestbook.getId()).thenReturn(1L);
		when(guestbook.getStatus()).thenReturn(Guestbook.Status.OPEN);
		when(guestbook.getMaxCharacters()).thenReturn(300);
		when(guestbooks.findFirstByOrderByIdAsc()).thenReturn(Optional.of(guestbook));
		when(characters.findByGuestbookIdAndDeviceId(1L, DEVICE)).thenReturn(Optional.empty());
	}

	@Test
	void 사진만으로_만들기를_시작한다_이름과_메시지는_고를_때_받는다() {
		GuestCharacter created = service.create(DEVICE, photo(), AGREED);

		assertThat(created.getName()).isNull();
		assertThat(created.getDialogue()).isNull();
		assertThat(created.getStatus()).isEqualTo(CharacterStatus.PENDING_CANDIDATES);
		verify(storage).put(eq("private/characters/%s/photo.jpg".formatted(created.getId())), any(), eq("image/jpeg")); // 원본 사진은 비공개
		ArgumentCaptor<GenerationJob> job = ArgumentCaptor.forClass(GenerationJob.class);
		verify(jobs).save(job.capture());
		assertThat(job.getValue().getType()).isEqualTo(GenerationJob.Type.CANDIDATES);
	}

	@Test
	void 만들기가_잠겨_있으면_새로_만들_수_없다() {
		// 하객 화면 버튼만 막으면 API 를 직접 불러 AI 비용을 쓸 수 있다. 서버도 막는다 (사진을 저장하기 전에)
		for (String closed : new String[] { "closed", null, "" }) {
			assertThatThrownBy(() -> service(closed).create(DEVICE, photo(), AGREED))
					.isInstanceOf(ApiException.class)
					.extracting("code").isEqualTo("CREATION_CLOSED");
		}
		verify(storage, never()).put(anyString(), any(), anyString());
		verify(jobs, never()).save(any());
	}

	@Test
	void 잠금_값이_open_도_closed_도_아니면_서버가_시작하지_않는다() {
		// "Open", "true" 같은 오타로 열린 줄 알았는데 닫혀 있거나 그 반대가 되지 않게
		assertThatThrownBy(() -> service("true")).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("CHARACTER_CREATION");
	}

	@Test
	void 필수_동의가_없으면_만들_수_없다() {
		// 화면이 체크박스로 먼저 막지만, 화면을 거치지 않은 요청도 있을 수 있어 서버가 한 번 더 확인한다
		for (CharacterService.Consent missing : List.of(
				new CharacterService.Consent(false, true, true),
				new CharacterService.Consent(true, false, true))) {
			assertThatThrownBy(() -> service.create(DEVICE, photo(), missing))
					.isInstanceOf(ApiException.class)
					.extracting("code").isEqualTo("CONSENT_REQUIRED");
		}
		verify(storage, never()).put(anyString(), any(), anyString()); // 동의 없이는 사진을 받아 두지도 않는다
	}

	@Test
	void 동의한_시각과_포트폴리오_동의_여부를_저장한다() {
		java.time.OffsetDateTime before = java.time.OffsetDateTime.now();

		GuestCharacter agreed = service.create(DEVICE, photo(), new CharacterService.Consent(true, true, true));

		assertThat(agreed.getConsentedAt()).isAfterOrEqualTo(before);
		assertThat(agreed.isPortfolioConsent()).isTrue();
	}

	@Test
	void 포트폴리오_동의는_선택이라_안_해도_만들_수_있다() {
		GuestCharacter created = service.create(DEVICE, photo(), AGREED);

		assertThat(created.isPortfolioConsent()).isFalse();
		assertThat(created.getStatus()).isEqualTo(CharacterStatus.PENDING_CANDIDATES);
	}

	@Test
	void 동시에_만들고_있는_작업이_다_차면_새로_만들기를_막는다() {
		// 서버는 AI 작업을 동시에 GenerationWorker.CONCURRENCY(3)개까지만 처리한다. 더 받으면 뒷사람은 앞사람들을 기다려야 해서
		// 하객 화면이 만들기 창을 열지 않고 "잠시 후" 안내를 띄운다. 창을 미리 열어 둔 사람이 사진을 보내도 여기서 막는다
		when(jobs.countActive()).thenReturn((long) com.wedding.guestbook.generation.GenerationWorker.CONCURRENCY);

		assertThatThrownBy(() -> service.create(DEVICE, photo(), AGREED))
				.isInstanceOf(ApiException.class)
				.extracting("code").isEqualTo("GENERATION_BUSY");
		verify(storage, never()).put(anyString(), any(), anyString()); // 사진을 받아 두지도 않는다
		assertThat(service.busy()).isTrue();
	}

	@Test
	void 하객_인원이_다_차면_가득_찼다고_알리고_새로_만들기를_막는다() {
		// 하객 화면은 만들기 창을 열기 전에 묻고(full), 가득 찼으면 창 대신 안내만 띄운다. 창을 거치지 않은 요청도 서버가 막는다
		when(characters.countByGuestbookIdAndDeletedFalse(1L)).thenReturn(300L);

		assertThat(service.full()).isTrue();
		assertThatThrownBy(() -> service.create(DEVICE, photo(), AGREED))
				.isInstanceOf(ApiException.class)
				.extracting("code").isEqualTo("GUESTBOOK_FULL");
		verify(storage, never()).put(anyString(), any(), anyString());
	}

	@Test
	void 한_명이라도_남았으면_가득_차지_않았다() {
		when(characters.countByGuestbookIdAndDeletedFalse(1L)).thenReturn(299L);

		assertThat(service.full()).isFalse();
	}

	@Test
	void 한_자리라도_비어_있으면_만들_수_있다() {
		when(jobs.countActive()).thenReturn((long) com.wedding.guestbook.generation.GenerationWorker.CONCURRENCY - 1);

		assertThat(service.busy()).isFalse();
		assertThat(service.create(DEVICE, photo(), AGREED).getStatus()).isEqualTo(CharacterStatus.PENDING_CANDIDATES);
	}

	@Test
	void 후보를_고를_때_이름과_메시지를_함께_저장한다() {
		GuestCharacter character = existing(CharacterStatus.CHOOSING);
		CharacterCandidate candidate = new CharacterCandidate(character.getId(), 0, 2, "characters/x/candidates/0-2.png");
		when(candidates.findById(7L)).thenReturn(Optional.of(candidate));
		when(characters.choose(any(), anyString(), anyString(), anyString(), any(), any(), any())).thenReturn(1);

		service.choose(DEVICE, 7L, "  하객  ", " 축하해요 ");

		verify(characters).choose(eq(character.getId()), eq("characters/x/candidates/0-2.png"), eq("하객"), eq("축하해요"),
				eq(CharacterStatus.CHOOSING), eq(CharacterStatus.PENDING_SPRITE), any());
		ArgumentCaptor<GenerationJob> job = ArgumentCaptor.forClass(GenerationJob.class);
		verify(jobs).save(job.capture());
		assertThat(job.getValue().getType()).isEqualTo(GenerationJob.Type.SPRITE);
	}

	@Test
	void 이름과_메시지의_비속어는_하트로_바꿔_저장한다() {
		GuestCharacter character = existing(CharacterStatus.CHOOSING);
		when(candidates.findById(7L))
				.thenReturn(Optional.of(new CharacterCandidate(character.getId(), 0, 0, "characters/x/candidates/0-0.png")));
		when(characters.choose(any(), anyString(), anyString(), anyString(), any(), any(), any())).thenReturn(1);

		service.choose(DEVICE, 7L, "병신", "씨발 좆같네");

		verify(characters).choose(any(), any(), eq("❤️❤️"), eq("❤️❤️ ❤️같네"), any(), any(), any());
	}

	@Test
	void 이름이_비어_있으면_이름을_입력하라고_한다() {
		assertChooseRejected("   ", "축하해요", "NAME_REQUIRED", "이름을 입력해 주세요.");
	}

	@Test
	void 축하_메시지가_비어_있으면_메시지를_입력하라고_한다() {
		assertChooseRejected("하객", null, "DIALOGUE_REQUIRED", "축하 메시지를 입력해 주세요.");
	}

	@Test
	void 이름은_10자까지() {
		assertChooseRejected("가".repeat(11), "축하해요", "INVALID_TEXT", "이름은 10자까지 쓸 수 있어요.");
		assertThat(chooseSucceeds("가".repeat(10), "축하해요")).isTrue();
	}

	@Test
	void 축하_메시지는_50자까지() {
		assertChooseRejected("하객", "가".repeat(51), "INVALID_TEXT", "축하 메시지는 50자까지 쓸 수 있어요.");
		assertThat(chooseSucceeds("하객", "가".repeat(50))).isTrue();
	}

	@Test
	void 길이는_앞뒤_공백을_뺀_글자로_센다() {
		assertThat(chooseSucceeds("  " + "가".repeat(10) + "  ", "축하해요")).isTrue();
	}

	@Test
	void 사진이_없으면_사진을_선택하라고_하고_아무것도_만들지_않는다() {
		MockMultipartFile empty = new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[0]);
		for (MockMultipartFile missing : new MockMultipartFile[] { null, empty }) {
			assertThatThrownBy(() -> service.create(DEVICE, missing, AGREED))
					.isInstanceOf(ApiException.class)
					.hasFieldOrPropertyWithValue("code", "PHOTO_REQUIRED")
					.hasMessage("사진을 선택해 주세요.");
		}
		verify(storage, never()).put(any(), any(), any());
		verify(jobs, never()).save(any());
	}

	@Test
	void 사진이_아닌_파일은_형식을_안내한다() {
		MockMultipartFile text = new MockMultipartFile("photo", "a.txt", "text/plain", new byte[] { 1 });
		assertThatThrownBy(() -> service.create(DEVICE, text, AGREED))
				.isInstanceOf(ApiException.class)
				.hasFieldOrPropertyWithValue("code", "INVALID_PHOTO");
	}

	private void assertChooseRejected(String name, String dialogue, String code, String message) {
		GuestCharacter character = existing(CharacterStatus.CHOOSING);
		when(candidates.findById(7L)).thenReturn(Optional.of(new CharacterCandidate(character.getId(), 0, 0, "k")));

		assertThatThrownBy(() -> service.choose(DEVICE, 7L, name, dialogue))
				.isInstanceOf(ApiException.class)
				.hasFieldOrPropertyWithValue("code", code)
				.hasMessage(message);
		verify(characters, never()).choose(any(), any(), any(), any(), any(), any(), any());
	}

	private boolean chooseSucceeds(String name, String dialogue) {
		GuestCharacter character = existing(CharacterStatus.CHOOSING);
		when(candidates.findById(7L)).thenReturn(Optional.of(new CharacterCandidate(character.getId(), 0, 0, "k")));
		when(characters.choose(any(), anyString(), anyString(), anyString(), any(), any(), any())).thenReturn(1);
		service.choose(DEVICE, 7L, name, dialogue);
		return true;
	}

	@Test
	void 후보는_다_만들어지기_전에도_저장된_것부터_보여준다() {
		GuestCharacter character = existing(CharacterStatus.PENDING_CANDIDATES);
		List<CharacterCandidate> saved = List.of(new CharacterCandidate(character.getId(), 0, 1, "k1"));
		when(candidates.findByCharacterIdAndRoundOrderBySlot(eq(character.getId()), anyShort())).thenReturn(saved);

		assertThat(service.currentCandidates(character)).isEqualTo(saved);
	}

	@Test
	void 후보를_고른_뒤에는_후보를_보여주지_않는다() {
		GuestCharacter character = existing(CharacterStatus.PENDING_SPRITE);

		assertThat(service.currentCandidates(character)).isEmpty();
	}

	@Test
	void 관리자가_삭제하면_표시만_켜고_내용과_파일은_그대로_둔다() {
		// 정원·방명록 목록에서만 빠진다. 나중에 복구해 달라고 하면 표시만 끄면 된다
		GuestCharacter character = finished();
		when(characters.findById(character.getId())).thenReturn(Optional.of(character));

		service.delete(character.getId());

		assertThat(character.isDeleted()).isTrue();
		assertThat(character.getName()).isEqualTo("하객");
		assertThat(character.getDialogue()).isEqualTo("축하해요");
		assertThat(character.getSpriteKey()).isEqualTo("characters/x/sprite.webp");
		assertThat(character.getDeviceId()).isEqualTo(DEVICE);
		verify(storage, never()).delete(any());
		verify(candidates, never()).deleteAll(any());
	}

	@Test
	void 만드는_중에도_삭제할_수_있다() {
		// 파일을 지우지 않으니 작업이 끝나며 저장하는 파일과 부딪힐 일이 없다
		GuestCharacter character = existing(CharacterStatus.PENDING_SPRITE);
		when(characters.findById(character.getId())).thenReturn(Optional.of(character));

		service.delete(character.getId());

		assertThat(character.isDeleted()).isTrue();
	}

	@Test
	void 없는_캐릭터를_삭제하면_404() {
		java.util.UUID unknown = java.util.UUID.randomUUID();
		when(characters.findById(unknown)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.delete(unknown))
				.isInstanceOf(ApiException.class)
				.hasFieldOrPropertyWithValue("code", "NO_CHARACTER");
	}

	@Test
	void 관리자_목록에는_삭제한_캐릭터가_없다() {
		GuestCharacter kept = finished();
		GuestCharacter deleted = finished();
		ReflectionTestUtils.setField(deleted, "deleted", true);
		when(characters.findByGuestbookIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(kept, deleted));

		assertThat(service.allForAdmin()).containsExactly(kept);
	}

	@Test
	void 보관_기간이_끝나면_포트폴리오_비동의와_관리자가_삭제한_캐릭터의_내용과_파일을_지운다() {
		// 동의 문구: 포트폴리오 활용에 동의하지 않으면 캐릭터와 메시지는 2027년 5월 1일에 삭제된다.
		// 관리자가 삭제한 캐릭터는 포트폴리오에 동의했어도 다시 보일 일이 없어 같이 지운다. 이 둘만 조회한다(findPurgeTargets)
		GuestCharacter done = finished();
		GuestCharacter making = existing(CharacterStatus.PENDING_CANDIDATES);
		making.attachPhoto("private/characters/y/photo.jpg");
		when(characters.findPurgeTargets(1L)).thenReturn(List.of(done, making));

		List<String> files = service.purgeExpired();

		// 파일은 부른 쪽이 DB 트랜잭션이 끝난 뒤 지운다. 후보마다 AI 원본(-source)도 같이
		assertThat(files).containsExactlyInAnyOrder("characters/x/candidates/0-0.webp", "private/characters/x/candidates/0-0-source",
				"characters/x/sprite.webp", "private/characters/y/photo.jpg");
		for (GuestCharacter c : List.of(done, making)) {
			assertThat(c.isDeleted()).isTrue();
			assertThat(c.getName()).isNull();
			assertThat(c.getDialogue()).isNull();
			assertThat(c.getImageKey()).isNull();
			assertThat(c.getSpriteKey()).isNull();
			assertThat(c.getPhotoKey()).isNull();
		}
		// 행은 DELETE 하지 않고(소프트 삭제) 후보 행도 남긴다. 그림 경로만 비운다
		verify(candidates, never()).deleteAll(any());
		CharacterCandidate candidate = candidates.findByCharacterIdAndRoundOrderBySlot(done.getId(), (short) 0).getFirst();
		assertThat(candidate.getImageKey()).isNull();
	}

	@Test
	void AI_를_쓸_수_없어서_실패했으면_횟수를_깎지_않고_다_썼어도_다시_시도할_수_있다() {
		// 하객 잘못이 아니다 (크레딧 소진·키 문제). 충전 뒤 다시 누르면 된다
		GuestCharacter failed = existing(CharacterStatus.FAILED);
		ReflectionTestUtils.setField(failed, "failureReason", FailureReason.AI_UNAVAILABLE);
		ReflectionTestUtils.setField(failed, "retryCount", GuestCharacter.MAX_RETRIES); // 이미 다 썼다
		ReflectionTestUtils.setField(failed, "imageKey", "characters/x/candidates/0-0.webp"); // 걷기 단계 (사진 필요 없음)
		when(characters.startRetryWithoutCount(eq(failed.getId()), eq(CharacterStatus.PENDING_SPRITE), any())).thenReturn(1);

		service.retry(DEVICE, null);

		verify(characters, never()).startRetry(any(), any(), anyInt(), any());
		ArgumentCaptor<GenerationJob> job = ArgumentCaptor.forClass(GenerationJob.class);
		verify(jobs).save(job.capture());
		assertThat(job.getValue().getType()).isEqualTo(GenerationJob.Type.SPRITE);
	}

	@Test
	void 일시_오류로_실패했고_횟수를_다_썼으면_다시_시도할_수_없다() {
		GuestCharacter failed = existing(CharacterStatus.FAILED);
		ReflectionTestUtils.setField(failed, "failureReason", FailureReason.SERVICE_ERROR);
		ReflectionTestUtils.setField(failed, "retryCount", GuestCharacter.MAX_RETRIES);

		assertThatThrownBy(() -> service.retry(DEVICE, null))
				.isInstanceOf(ApiException.class)
				.extracting("code").isEqualTo("NO_RETRIES_LEFT");
	}

	@Test
	void 삭제한_캐릭터만_따로_볼_수_있다() {
		GuestCharacter shown = GuestCharacter.create(1L, "a");
		GuestCharacter removed = GuestCharacter.create(1L, "b");
		removed.markDeleted();
		when(characters.findByGuestbookIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(shown, removed));

		assertThat(service.allForAdmin()).containsExactly(shown);
		assertThat(service.deletedForAdmin()).containsExactly(removed);
	}

	@Test
	void 관리자에게는_이름을_쓰기_전이어도_만들어진_그림을_보여_준다() {
		// 고른 그림(imageKey)은 이름을 쓸 때 정해진다. 그 전에는 빈칸이라 누가 누구인지 알 수 없었다
		GuestCharacter choosing = existing(CharacterStatus.CHOOSING);
		when(candidates.findByCharacterIdAndRoundOrderBySlot(eq(choosing.getId()), anyShort()))
				.thenReturn(List.of(new CharacterCandidate(choosing.getId(), (short) 0, 0, "characters/x/candidates/0-0-a.webp")));
		GuestCharacter making = GuestCharacter.create(1L, "making"); // 아직 그림이 없다

		assertThat(service.imageForAdmin(choosing)).isEqualTo("characters/x/candidates/0-0-a.webp");
		assertThat(service.imageForAdmin(making)).isNull();
		assertThat(service.imageForAdmin(finished())).isNotNull();
	}

	@Test
	void 완전_삭제는_기록을_지우고_지울_파일을_모두_알려_준다() {
		GuestCharacter character = finished();
		character.markDeleted();
		when(characters.findById(character.getId())).thenReturn(Optional.of(character));
		String image = character.getImageKey();

		List<String> files = service.deletePermanently(character.getId());

		assertThat(files).contains(image, CharacterGenerationProcessor.sourceKey(image), character.getSpriteKey());
		verify(characters).delete(character);
		verify(storage, never()).delete(anyString()); // 파일은 DB 트랜잭션이 끝난 뒤 부른 쪽이 지운다
	}

	@Test
	void 삭제하지_않은_캐릭터는_완전_삭제할_수_없다() {
		// 되돌릴 수 없는 일이라 두 단계로: 먼저 삭제(정원에서 빼기), 그다음 삭제된 캐릭터에서 완전 삭제
		GuestCharacter character = finished();
		when(characters.findById(character.getId())).thenReturn(Optional.of(character));

		assertThatThrownBy(() -> service.deletePermanently(character.getId()))
				.isInstanceOf(ApiException.class).extracting("code").isEqualTo("NOT_DELETED");
		verify(characters, never()).delete(any());
	}

	@Test
	void AI_가_만드는_중이면_완전_삭제를_미룬다() {
		// 기록을 먼저 지우면 뒤늦게 만들어진 그림 파일이 주인 없이 저장소에 남는다
		GuestCharacter character = existing(CharacterStatus.PENDING_SPRITE);
		character.markDeleted();
		when(characters.findById(character.getId())).thenReturn(Optional.of(character));

		assertThatThrownBy(() -> service.deletePermanently(character.getId()))
				.isInstanceOf(ApiException.class).extracting("code").isEqualTo("STILL_GENERATING");
		verify(characters, never()).delete(any());
	}

	/** 다 만든 캐릭터: 후보 0번을 골라 걷기 시트까지 있다 */
	private GuestCharacter finished() {
		GuestCharacter character = GuestCharacter.create(1L, DEVICE);
		ReflectionTestUtils.setField(character, "status", CharacterStatus.COMPLETE);
		ReflectionTestUtils.setField(character, "name", "하객");
		ReflectionTestUtils.setField(character, "dialogue", "축하해요");
		ReflectionTestUtils.setField(character, "imageKey", "characters/x/candidates/0-0.webp");
		ReflectionTestUtils.setField(character, "spriteKey", "characters/x/sprite.webp");
		when(candidates.findByCharacterIdAndRoundOrderBySlot(eq(character.getId()), anyShort()))
				.thenReturn(List.of(new CharacterCandidate(character.getId(), 0, 0, "characters/x/candidates/0-0.webp")));
		return character;
	}

	/** 이 기기에 이미 있는 캐릭터 (상태만 원하는 값으로) */
	private GuestCharacter existing(CharacterStatus status) {
		GuestCharacter character = GuestCharacter.create(1L, DEVICE);
		ReflectionTestUtils.setField(character, "status", status); // 상태 전이는 다른 테스트가 확인한다
		when(characters.findByGuestbookIdAndDeviceId(1L, DEVICE)).thenReturn(Optional.of(character));
		return character;
	}

	private static MockMultipartFile photo() {
		return new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[] { 1, 2, 3 });
	}
}
