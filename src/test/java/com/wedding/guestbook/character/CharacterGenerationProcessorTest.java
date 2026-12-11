package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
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
import javax.imageio.ImageIO;

import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.generation.AiUnavailableException;
import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.CandidateGenerator;
import com.wedding.guestbook.generation.FakeImageGenerator;
import com.wedding.guestbook.generation.ImagePostProcessor;
import com.wedding.guestbook.generation.PhotoRejectedException;
import com.wedding.guestbook.generation.SpriteSheetGenerator;
import com.wedding.guestbook.storage.StorageService;

/**
 * 후보 생성의 돈 아끼기 규칙.
 * - 이미 저장된 후보 칸은 다시 만들지 않는다 (재시도 때 빠진 칸만)
 * - 성공한 장은 실패와 상관없이 바로 저장한다
 * - 사진 거절은 재시도해도 소용없으니 전용 예외, 단 1장이라도 있으면 그걸로 고르게 한다
 * - 후보가 다 준비되면 원본 사진은 지운다 (개인정보)
 */
class CharacterGenerationProcessorTest {

	private static final String PHOTO_KEY = "private/characters/x/photo.jpg";

	private final GuestCharacterRepository characters = mock(GuestCharacterRepository.class);
	private final CharacterCandidateRepository candidates = mock(CharacterCandidateRepository.class);
	private final MemoryStorage storage = new MemoryStorage();
	private final ScriptedGenerator generator = new ScriptedGenerator();
	private final RecordingSpriteGenerator spriteGenerator = new RecordingSpriteGenerator();
	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	/** DB 에 저장된 후보 (mock 저장소가 save 를 받으면 여기에 쌓인다) */
	private final List<CharacterCandidate> savedCandidates = Collections.synchronizedList(new ArrayList<>());

	private GuestCharacter character;
	private CharacterGenerationProcessor processor;

	@BeforeEach
	void setUp() {
		character = GuestCharacter.create(1L, "device");
		character.attachPhoto(PHOTO_KEY);
		storage.put(PHOTO_KEY, new byte[] { 1 }, "image/jpeg");

		when(characters.findById(character.getId())).thenReturn(Optional.of(character));
		when(candidates.findByCharacterIdAndRoundOrderBySlot(eq(character.getId()), anyShort()))
				.thenAnswer(inv -> List.copyOf(savedCandidates));
		when(candidates.save(any())).thenAnswer(inv -> {
			savedCandidates.add(inv.getArgument(0));
			return inv.getArgument(0);
		});

		processor = processor(2);
	}

	/** @param candidateCount 하객마다 만들 후보 수 (CANDIDATE_COUNT 설정) */
	private CharacterGenerationProcessor processor(int candidateCount) {
		AppProperties props = new AppProperties(null, null, null,
				new AppProperties.Generation("fake", candidateCount, "fake", null, null, null, null), null, null, null);
		return new CharacterGenerationProcessor(characters, candidates, generator, spriteGenerator,
				new ImagePostProcessor(), storage, new DirectTransactionTemplate(), executor, props);
	}

	@AfterEach
	void tearDown() {
		executor.shutdown();
	}

	@Test
	void 설정이_2면_후보_두_장을_만들어_고르게_한다() {
		processor.generateCandidates(character.getId());

		assertThat(slots()).containsExactlyInAnyOrder(0, 1);
		assertThat(generator.calls.values()).containsOnly(1); // 한 장씩만
	}

	@Test
	void 설정이_1이면_후보_한_장만_만든다() {
		// 운영은 아직 1장 (2장 고르기는 로컬에서 시험 중). 두 장을 만들면 쓰지도 않을 그림에 돈이 든다
		processor(1).generateCandidates(character.getId());

		assertThat(slots()).containsExactly(0);
		assertThat(generator.calledSlots).hasSize(1);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
	}

	@Test
	void 후보_수_설정이_범위를_벗어나면_시작하지_않는다() {
		// 0 이면 만들 것이 없어 빈 고르기 화면이 되고, 큰 값은 하객마다 AI 비용이 그만큼 든다
		for (int count : new int[] { 0, 5 }) {
			assertThatThrownBy(() -> processor(count)).isInstanceOf(IllegalStateException.class).hasMessageContaining("CANDIDATE_COUNT");
		}
	}

	@Test
	void 한_장만_실패하면_재시도_때_그_장만_다시_만든다() {
		generator.failWith.put(1, new IllegalStateException("timeout"));
		assertThatThrownBy(() -> processor.generateCandidates(character.getId())).isInstanceOf(IllegalStateException.class);
		assertThat(slots()).containsExactly(0); // 돈 들인 한 장은 남는다

		generator.failWith.clear();
		processor.generateCandidates(character.getId());

		assertThat(slots()).containsExactlyInAnyOrder(0, 1);
		assertThat(generator.calls.get(0)).isEqualTo(1);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
	}

	@Test
	void 한_장만_거절되면_남은_한_장으로_고르기_단계로_간다() {
		generator.failWith.put(1, new PhotoRejectedException("거절"));

		processor.generateCandidates(character.getId());

		assertThat(slots()).containsExactly(0);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
	}

	@Test
	void 캐릭터가_만들어지면_고르기_단계로_가고_원본_사진을_지운다() {
		processor.generateCandidates(character.getId());

		assertThat(slots()).containsExactlyInAnyOrder(0, 1);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
		assertThat(character.getPhotoKey()).isNull();
		assertThat(storage.files).doesNotContainKey(PHOTO_KEY);
	}

	@Test
	void 재시도_때_이미_저장돼_있으면_다시_만들지_않는다() {
		// 저장 직후 서버가 꺼지는 등으로 작업만 다시 돈 경우: 돈 들인 결과를 두 번 만들지 않는다
		savedCandidates.add(new CharacterCandidate(character.getId(), 0, 0, "c0"));
		slot1AlreadySaved();

		processor.generateCandidates(character.getId());

		assertThat(generator.calledSlots).isEmpty();
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.CHOOSING);
	}

	@Test
	void 일시적_오류면_재시도하게_예외를_던지고_사진을_남긴다() {
		generator.failWith.put(0, new IllegalStateException("timeout"));
		generator.failWith.put(1, new IllegalStateException("timeout"));

		assertThatThrownBy(() -> processor.generateCandidates(character.getId()))
				.isNotInstanceOf(PhotoRejectedException.class);

		assertThat(slots()).isEmpty();
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.PENDING_CANDIDATES);
		assertThat(character.getPhotoKey()).isEqualTo(PHOTO_KEY); // 재시도에 필요해서 남긴다
	}

	@Test
	void AI_를_쓸_수_없으면_그_예외를_그대로_알린다() {
		// 크레딧 소진은 다시 해도 소용없다: 워커가 알아보고 재시도하지 않게 일반 실패로 감싸지 않는다
		generator.failWith.put(0, new AiUnavailableException(402));

		assertThatThrownBy(() -> processor.generateCandidates(character.getId()))
				.isInstanceOf(AiUnavailableException.class);
		assertThat(character.getPhotoKey()).isEqualTo(PHOTO_KEY); // 충전 뒤 같은 사진으로 다시 만들 수 있게 남긴다
	}

	@Test
	void 사진_거절이면_사진_거절_예외() {
		for (int slot = 0; slot < 2; slot++) {
			generator.failWith.put(slot, new PhotoRejectedException("거절"));
		}

		assertThatThrownBy(() -> processor.generateCandidates(character.getId()))
				.isInstanceOf(PhotoRejectedException.class);
		assertThat(savedCandidates).isEmpty();
	}

	@Test
	void 포기할_때_후보가_한_장이라도_있으면_실패가_아니라_고르기_단계로() {
		savedCandidates.add(new CharacterCandidate(character.getId(), 0, 0, "c0"));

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

	@Test
	void 후보마다_AI_원본도_같이_저장한다_걷기_시트를_또렷한_원본으로_만들려고() {
		processor.generateCandidates(character.getId());

		for (CharacterCandidate candidate : savedCandidates) {
			// AI 원본은 비공개 (공개 버킷에 둘 이유가 없다)
			String source = CharacterGenerationProcessor.sourceKey(candidate.getImageKey());
			assertThat(source).startsWith("private/");
			assertThat(storage.files).containsKey(source);
		}
		assertThat(savedCandidates).hasSize(2);
	}

	@Test
	void 머리가_작고_몸이_긴_캐릭터는_한_번_다시_만든다() throws IOException {
		generator.oddTimes.put(0, 1);
		generator.odd = ScriptedGenerator::tallPerson; // 첫 번째만 길쭉하게

		processor.generateCandidates(character.getId());

		assertThat(generator.calls.get(0)).isEqualTo(2);
		assertThat(ImagePostProcessor.headRatioOk(new ImagePostProcessor().headRatio(saved()))).isTrue();
	}

	@Test
	void 머리가_너무_큰_캐릭터도_한_번_다시_만든다() throws IOException {
		generator.oddTimes.put(0, 1);
		generator.odd = ScriptedGenerator::bigHeadPerson;

		processor.generateCandidates(character.getId());

		assertThat(generator.calls.get(0)).isEqualTo(2);
		assertThat(ImagePostProcessor.headRatioOk(new ImagePostProcessor().headRatio(saved()))).isTrue();
	}

	@Test
	void 다시_만들어도_비율이_틀리면_더_만들지_않고_목표에_가까운_쪽을_저장한다() throws IOException {
		slot1AlreadySaved(); // 0번 장만 본다
		generator.oddTimes.put(0, 99);
		generator.odd = ScriptedGenerator::tallPerson;

		processor.generateCandidates(character.getId());

		assertThat(generator.calls.get(0)).isEqualTo(2); // 비용 상한: 최대 2장
		assertThat(slots()).containsExactly(1, 0);
	}

	@Test
	void 얼굴이_반대쪽을_보는_캐릭터는_사진을_좌우로_뒤집어_한_번_다시_만든다() throws IOException {
		// 실제 운영 (2026-12-10): 사진 속 사람이 오른쪽을 보고 있어 얼굴·몸은 오른쪽, 발만 템플릿대로 왼쪽인 캐릭터가 나왔다.
		// 사진을 뒤집어 보내면 사람도 왼쪽을 보게 되어 템플릿과 맞는다
		slot1AlreadySaved(); // 0번 장만 본다
		storage.files.put(PHOTO_KEY, ScriptedGenerator.halfRedPhoto());
		generator.oddTimes.put(0, 1);
		generator.odd = () -> ScriptedGenerator.facingPerson(false);

		processor.generateCandidates(character.getId());

		assertThat(generator.photos).hasSize(2);
		assertThat(redOnLeft(generator.photos.get(0))).isTrue();
		assertThat(redOnLeft(generator.photos.get(1))).isFalse(); // 뒤집힌 사진
		assertThat(new ImagePostProcessor().facesRight(saved())).isFalse();
	}

	@Test
	void 다시_만들어도_반대쪽을_보면_그림을_통째로_뒤집어_쓰고_더_만들지_않는다() throws IOException {
		generator.oddTimes.put(0, 99);
		generator.odd = () -> ScriptedGenerator.facingPerson(false);

		processor.generateCandidates(character.getId());

		assertThat(generator.calls.get(0)).isEqualTo(2); // 비용 상한: 최대 2장
		assertThat(new ImagePostProcessor().facesRight(saved())).isFalse();
	}

	private static boolean redOnLeft(byte[] image) throws IOException {
		return (ImageIO.read(new ByteArrayInputStream(image)).getRGB(2, 5) & 0xFFFFFF) == 0xFF0000;
	}

	private byte[] saved() {
		return storage.files.get(savedCandidates.stream().filter(c -> c.getSlot() == 0).findFirst().orElseThrow().getImageKey());
	}

	/** 1번 장은 이미 저장돼 있다고 치고 0번 장만 보는 테스트용 */
	private void slot1AlreadySaved() {
		savedCandidates.add(new CharacterCandidate(character.getId(), 0, 1, "c1"));
	}

	@Test
	void 걷기_시트는_고른_후보의_AI_원본으로_만들고_12칸_시트로_저장한다() throws IOException {
		byte[] source = new FakeImageGenerator().generateCandidate(new byte[0], "image/jpeg", 2);
		chose(2, source);

		processor.generateSpriteSheet(character.getId());

		assertThat(spriteGenerator.input).isEqualTo(source);
		BufferedImage sheet = ImageIO.read(new ByteArrayInputStream(storage.files.get(character.getSpriteKey())));
		assertThat(sheet.getWidth()).isEqualTo(ImagePostProcessor.CHARACTER_SIZE * 4);
		assertThat(sheet.getHeight()).isEqualTo(ImagePostProcessor.CHARACTER_SIZE * 3);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.COMPLETE);
	}

	@Test
	void 후보는_무손실_WebP_로_만들_때마다_새_이름으로_저장한다() {
		processor.generateCandidates(character.getId());

		// 같은 주소의 내용이 바뀌지 않아야 CDN·브라우저가 오래 보관해도 예전 그림이 나오지 않는다
		String key = savedCandidates.getFirst().getImageKey();
		assertThat(key).matches("characters/%s/candidates/0-[01]-[0-9a-f]{8}[.]webp".formatted(character.getId()));
		assertThat(storage.contentTypes.get(key)).isEqualTo("image/webp");
		assertThat(isWebp(storage.files.get(key))).isTrue();
	}

	@Test
	void 걷기_시트는_무손실_WebP_로_만들_때마다_새_이름으로_저장한다() {
		chose(0, null);

		processor.generateSpriteSheet(character.getId());

		assertThat(character.getSpriteKey()).matches("characters/%s/sprite-[0-9a-f]{8}[.]webp".formatted(character.getId()));
		assertThat(storage.contentTypes.get(character.getSpriteKey())).isEqualTo("image/webp");
		assertThat(isWebp(storage.files.get(character.getSpriteKey()))).isTrue();
	}

	@Test
	void 걷기_시트가_정지_그림과_다르면_관리자가_볼_수_있게_적어_둔다() {
		// 가짜 걷기 시트의 옷은 늘 0번 후보 색이다 → 2번 후보를 고르면 옷 색이 다르다. 다시 만들지는 않는다 (비용)
		chose(2, null);
		processor.generateSpriteSheet(character.getId());
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.COMPLETE);
		assertThat(character.spriteIssues()).contains(com.wedding.guestbook.generation.SheetIssue.CLOTHES_COLOR);

		chose(0, null);
		processor.generateSpriteSheet(character.getId());
		assertThat(character.spriteIssues()).isEmpty(); // 다시 만들어 괜찮아지면 지워진다
	}

	@Test
	void 걷기_시트를_다시_만들면_새_이름으로_저장하고_예전_파일은_지운다() {
		chose(0, null);
		processor.generateSpriteSheet(character.getId());
		String first = character.getSpriteKey();
		ReflectionTestUtils.setField(character, "status", CharacterStatus.PENDING_SPRITE);

		processor.generateSpriteSheet(character.getId());

		assertThat(character.getSpriteKey()).isNotEqualTo(first);
		assertThat(storage.files).containsKey(character.getSpriteKey()).doesNotContainKey(first);
	}

	@Test
	void PNG_후보도_AI_원본을_찾아_걷기_시트를_만든다() {
		byte[] source = new FakeImageGenerator().generateCandidate(new byte[0], "image/jpeg", 1);
		chose(1, source, "png");

		processor.generateSpriteSheet(character.getId());

		assertThat(spriteGenerator.input).isEqualTo(source);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.COMPLETE);
	}

	@Test
	void AI_원본_키는_확장자와_상관없이_후보_키에서_만들고_비공개다() {
		assertThat(CharacterGenerationProcessor.sourceKey("characters/x/candidates/0-0-ab12cd34.webp"))
				.isEqualTo("private/characters/x/candidates/0-0-ab12cd34-source");
		assertThat(CharacterGenerationProcessor.sourceKey("characters/x/candidates/0-0.png")).isEqualTo("private/characters/x/candidates/0-0-source");
		// 폴더 이름의 점은 확장자가 아니다
		assertThat(CharacterGenerationProcessor.sourceKey("characters/a.b/candidates/0-0")).isEqualTo("private/characters/a.b/candidates/0-0-source");
	}

	private static boolean isWebp(byte[] file) {
		return file != null && file.length > 12
				&& new String(file, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
				&& new String(file, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("WEBP");
	}

	@Test
	void 원본이_없는_예전_캐릭터는_후보_그림으로_걷기_시트를_만든다() {
		byte[] candidate = chose(1, null);

		processor.generateSpriteSheet(character.getId());

		assertThat(spriteGenerator.input).isEqualTo(candidate);
		assertThat(character.getStatus()).isEqualTo(CharacterStatus.COMPLETE);
	}

	/** slot 번 후보를 고른 상태로 만든다 (원본이 null 이면 원본 없이). 저장한 후보 그림을 돌려준다 */
	private byte[] chose(int slot, byte[] source) {
		return chose(slot, source, "webp");
	}

	/** extension: 지금 저장 형식은 webp, 이 기능 전에 만든 후보는 png */
	private byte[] chose(int slot, byte[] source, String extension) {
		String key = "characters/%s/candidates/0-%d.%s".formatted(character.getId(), slot, extension);
		byte[] candidate = new ImagePostProcessor().candidate(new FakeImageGenerator().generateCandidate(new byte[0], "image/jpeg", slot));
		storage.put(key, candidate, "image/png");
		if (source != null) {
			storage.put(CharacterGenerationProcessor.sourceKey(key), source, "image/jpeg");
		}
		ReflectionTestUtils.setField(character, "imageKey", key);
		ReflectionTestUtils.setField(character, "status", CharacterStatus.PENDING_SPRITE);
		return candidate;
	}

	private List<Integer> slots() {
		return savedCandidates.stream().map(c -> (int) c.getSlot()).toList();
	}

	/** 칸마다 성공(가짜 그림) 또는 정해 둔 예외. oddTimes 칸은 그 횟수만큼 비율이 틀린 그림(odd)을 준다 */
	private static class ScriptedGenerator implements CandidateGenerator {
		final Map<Integer, RuntimeException> failWith = new ConcurrentHashMap<>();
		final Set<Integer> calledSlots = ConcurrentHashMap.newKeySet();
		final Map<Integer, Integer> oddTimes = new ConcurrentHashMap<>();
		volatile java.util.function.Supplier<byte[]> odd = ScriptedGenerator::tallPerson;
		final Map<Integer, Integer> calls = new ConcurrentHashMap<>();
		final List<byte[]> photos = Collections.synchronizedList(new ArrayList<>());
		private final FakeImageGenerator fake = new FakeImageGenerator();

		@Override
		public byte[] generateCandidate(byte[] photo, String photoMimeType, int slot) {
			calledSlots.add(slot);
			photos.add(photo);
			int call = calls.merge(slot, 1, Integer::sum);
			RuntimeException error = failWith.get(slot);
			if (error != null) {
				throw error;
			}
			if (call <= oddTimes.getOrDefault(slot, 0)) {
				return odd.get();
			}
			return fake.generateCandidate(photo, photoMimeType, slot);
		}

		/** 머리 폭 12 / 키 60 = 0.2 */
		static byte[] tallPerson() {
			return person(26, 12, 12, 48);
		}

		/** 머리 폭 40 / 키 60 = 0.67 */
		static byte[] bigHeadPerson() {
			return person(12, 40, 30, 30);
		}

		/** 머리 폭 26 / 키 60 = 0.43 (비율은 맞음), 얼굴이 머리의 왼쪽 또는 오른쪽으로 치우침 */
		static byte[] facingPerson(boolean left) {
			BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			g.setColor(Color.DARK_GRAY);
			g.fillRect(19, 2, 26, 24);
			g.fillRect(24, 26, 16, 36);
			g.setColor(new Color(0xF2C8A8));
			g.fillRect(left ? 20 : 30, 10, 14, 13);
			g.dispose();
			return png(img);
		}

		/** 왼쪽 절반만 빨간 사진 (뒤집혔는지 알아보려고) */
		static byte[] halfRedPhoto() {
			BufferedImage img = new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = img.createGraphics();
			g.setColor(Color.RED);
			g.fillRect(0, 0, 10, 10);
			g.dispose();
			return png(img);
		}

		private static byte[] png(BufferedImage img) {
			try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
				ImageIO.write(img, "png", out);
				return out.toByteArray();
			}
			catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}

		private static byte[] person(int headX, int headWidth, int headHeight, int bodyHeight) {
			BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			g.setColor(Color.DARK_GRAY);
			g.fillRect(headX, 2, headWidth, headHeight);
			g.fillRect(24, 2 + headHeight, 16, bodyHeight);
			g.dispose();
			try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
				ImageIO.write(img, "png", out);
				return out.toByteArray();
			}
			catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	/** 가짜 걷기 생성기에 무엇을 보냈는지 기록 */
	private static class RecordingSpriteGenerator implements SpriteSheetGenerator {
		volatile byte[] input;

		@Override
		public byte[] generateSpriteSheet(byte[] character) {
			input = character;
			return new FakeImageGenerator().generateSpriteSheet(character);
		}
	}

	private static class MemoryStorage implements StorageService {
		final Map<String, byte[]> files = new ConcurrentHashMap<>();
		final Map<String, String> contentTypes = new ConcurrentHashMap<>();

		@Override
		public void put(String key, byte[] content, String contentType) {
			files.put(key, content);
			contentTypes.put(key, contentType);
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
