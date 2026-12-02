package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.generation.CandidateGenerator;
import com.wedding.guestbook.generation.FakeImageGenerator;
import com.wedding.guestbook.generation.ImagePostProcessor;
import com.wedding.guestbook.generation.PhotoRejectedException;
import com.wedding.guestbook.storage.StorageService;

/**
 * 후보 생성의 돈 아끼기 규칙.
 * - 이미 저장된 후보 칸은 다시 만들지 않는다 (재시도 때 빠진 칸만)
 * - 성공한 장은 실패와 상관없이 바로 저장한다
 * - 사진 거절은 재시도해도 소용없으니 전용 예외, 단 1장이라도 있으면 그걸로 고르게 한다
 * - 후보가 다 준비되면 원본 사진은 지운다 (개인정보)
 */
class CharacterGenerationProcessorTest {

	private static final String PHOTO_KEY = "characters/x/photo.jpg";

	private final GuestCharacterRepository characters = mock(GuestCharacterRepository.class);
	private final CharacterCandidateRepository candidates = mock(CharacterCandidateRepository.class);
	private final MemoryStorage storage = new MemoryStorage();
	private final ScriptedGenerator generator = new ScriptedGenerator();
	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	/** DB 에 저장된 후보 (mock 저장소가 save 를 받으면 여기에 쌓인다) */
	private final List<CharacterCandidate> savedCandidates = Collections.synchronizedList(new ArrayList<>());

	private GuestCharacter character;
	private CharacterGenerationProcessor processor;

	@BeforeEach
	void setUp() {
		character = GuestCharacter.create(1L, "device", "하객", "축하해요");
		character.attachPhoto(PHOTO_KEY);
		storage.put(PHOTO_KEY, new byte[] { 1 }, "image/jpeg");

		when(characters.findById(character.getId())).thenReturn(Optional.of(character));
		when(candidates.findByCharacterIdAndRoundOrderBySlot(eq(character.getId()), anyShort()))
				.thenAnswer(inv -> List.copyOf(savedCandidates));
		when(candidates.save(any())).thenAnswer(inv -> {
			savedCandidates.add(inv.getArgument(0));
			return inv.getArgument(0);
		});

		processor = new CharacterGenerationProcessor(characters, candidates, generator, new FakeImageGenerator(),
				new ImagePostProcessor(), storage, new DirectTransactionTemplate(), executor);
	}

	@AfterEach
	void tearDown() {
		executor.shutdown();
	}

	@Test
	void 네_장_모두_성공하면_고르기_단계로_가고_원본_사진을_지운다() {
		processor.generateCandidates(character.getId());

		assertThat(slots()).containsExactlyInAnyOrder(0, 1, 2, 3);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
		assertThat(character.getPhotoKey()).isNull();
		assertThat(storage.files).doesNotContainKey(PHOTO_KEY);
	}

	@Test
	void 재시도_때는_이미_저장된_칸은_다시_만들지_않는다() {
		savedCandidates.add(new CharacterCandidate(character.getId(), 0, 0, "c0"));
		savedCandidates.add(new CharacterCandidate(character.getId(), 0, 2, "c2"));

		processor.generateCandidates(character.getId());

		assertThat(generator.calledSlots).containsExactlyInAnyOrder(1, 3);
		assertThat(slots()).containsExactlyInAnyOrder(0, 1, 2, 3);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
	}

	@Test
	void 일시적_오류로_일부가_실패하면_성공한_장은_저장하고_재시도하게_예외를_던진다() {
		generator.failWith.put(2, new IllegalStateException("timeout"));

		assertThatThrownBy(() -> processor.generateCandidates(character.getId()))
				.isNotInstanceOf(PhotoRejectedException.class);

		assertThat(slots()).containsExactlyInAnyOrder(0, 1, 3);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.PENDING_CANDIDATES);
		assertThat(character.getPhotoKey()).isEqualTo(PHOTO_KEY); // 재시도에 필요해서 남긴다
	}

	@Test
	void 일부만_사진_거절이면_재시도하지_않고_성공한_장으로_고르게_한다() {
		generator.failWith.put(1, new PhotoRejectedException("거절"));

		processor.generateCandidates(character.getId());

		assertThat(slots()).containsExactlyInAnyOrder(0, 2, 3);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
	}

	@Test
	void 모두_사진_거절이면_사진_거절_예외() {
		for (int slot = 0; slot < CandidateGenerator.CANDIDATE_COUNT; slot++) {
			generator.failWith.put(slot, new PhotoRejectedException("거절"));
		}

		assertThatThrownBy(() -> processor.generateCandidates(character.getId()))
				.isInstanceOf(PhotoRejectedException.class);
		assertThat(savedCandidates).isEmpty();
	}

	@Test
	void 포기할_때_후보가_한_장이라도_있으면_실패가_아니라_고르기_단계로() {
		savedCandidates.add(new CharacterCandidate(character.getId(), 0, 3, "c3"));

		processor.giveUp(character.getId(), FailureReason.SERVICE_ERROR);

		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
		assertThat(character.getFailureReason()).isNull();
		assertThat(storage.files).doesNotContainKey(PHOTO_KEY);
	}

	@Test
	void 포기할_때_후보가_없으면_실패_이유를_남긴다_서비스_오류면_같은_사진으로_재시도하게_사진을_남긴다() {
		processor.giveUp(character.getId(), FailureReason.SERVICE_ERROR);

		assertThat(character.getStatus()).isEqualTo(CharacterStatus.FAILED);
		assertThat(character.getFailureReason()).isEqualTo(FailureReason.SERVICE_ERROR);
		assertThat(storage.files).containsKey(PHOTO_KEY);
	}

	@Test
	void 사진_거절로_포기하면_쓸모없는_원본_사진을_지운다() {
		processor.giveUp(character.getId(), FailureReason.PHOTO_REJECTED);

		assertThat(character.getStatus()).isEqualTo(CharacterStatus.FAILED);
		assertThat(character.getFailureReason()).isEqualTo(FailureReason.PHOTO_REJECTED);
		assertThat(character.getPhotoKey()).isNull();
		assertThat(storage.files).doesNotContainKey(PHOTO_KEY);
	}

	private List<Integer> slots() {
		return savedCandidates.stream().map(c -> (int) c.getSlot()).toList();
	}

	/** 칸마다 성공(가짜 그림) 또는 정해 둔 예외 */
	private static class ScriptedGenerator implements CandidateGenerator {
		final Map<Integer, RuntimeException> failWith = new ConcurrentHashMap<>();
		final Set<Integer> calledSlots = ConcurrentHashMap.newKeySet();
		private final FakeImageGenerator fake = new FakeImageGenerator();

		@Override
		public byte[] generateCandidate(byte[] photo, String photoMimeType, int slot) {
			calledSlots.add(slot);
			RuntimeException error = failWith.get(slot);
			if (error != null) {
				throw error;
			}
			return fake.generateCandidate(photo, photoMimeType, slot);
		}
	}

	private static class MemoryStorage implements StorageService {
		final Map<String, byte[]> files = new ConcurrentHashMap<>();

		@Override
		public void put(String key, byte[] content, String contentType) {
			files.put(key, content);
		}

		@Override
		public byte[] get(String key) {
			return files.get(key);
		}

		@Override
		public void delete(String key) {
			files.remove(key);
		}

		@Override
		public String publicUrl(String key) {
			return "/files/" + key;
		}
	}

	/** 실제 트랜잭션 없이 콜백만 실행 */
	private static class DirectTransactionTemplate extends TransactionTemplate {
		@Override
		public <T> T execute(TransactionCallback<T> action) {
			return action.doInTransaction(mock(TransactionStatus.class));
		}
	}
}
