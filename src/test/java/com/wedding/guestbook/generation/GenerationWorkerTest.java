package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.character.CharacterGenerationProcessor;
import com.wedding.guestbook.character.FailureReason;

/**
 * 워커는 AI 작업을 동시에 CONCURRENCY(3)개까지만 처리한다.
 * 하나씩만 하면 식장에서 여러 명이 동시에 만들 때 뒷사람이 한참 기다리고, 무제한이면 2K 그림 처리 메모리로 서버가 버티지 못한다.
 */
class GenerationWorkerTest {

	private final GenerationJobRepository jobs = mock(GenerationJobRepository.class);
	private final CharacterGenerationProcessor processor = mock(CharacterGenerationProcessor.class);
	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
	private final AiHealth aiHealth = new AiHealth();
	private final GenerationWorker worker = new GenerationWorker(jobs, processor, new DirectTransactionTemplate(), executor, aiHealth);

	@AfterEach
	void tearDown() {
		executor.shutdownNow();
	}

	@Test
	void 대기_작업이_많아도_동시에_3개까지만_처리한다() throws Exception {
		when(jobs.lockNextQueued()).thenAnswer(inv -> Optional.of(GenerationJob.queue(UUID.randomUUID(), GenerationJob.Type.CANDIDATES)));
		AtomicInteger running = new AtomicInteger();
		CountDownLatch release = new CountDownLatch(1);
		doAnswer(inv -> {
			running.incrementAndGet();
			release.await(5, TimeUnit.SECONDS); // AI 호출 중 (끝나지 않게 붙잡아 둔다)
			return null;
		}).when(processor).generateCandidates(any());

		worker.poll();
		worker.poll(); // 다음 주기에도 자리가 없으면 더 꺼내지 않는다
		Thread.sleep(200);

		assertThat(running.get()).isEqualTo(GenerationWorker.CONCURRENCY);
		Mockito.verify(jobs, Mockito.times(GenerationWorker.CONCURRENCY)).lockNextQueued();
		release.countDown();
	}

	@Test
	void 하나가_끝나면_그_자리에_다음_작업을_꺼낸다() throws Exception {
		when(jobs.lockNextQueued()).thenAnswer(inv -> Optional.of(GenerationJob.queue(UUID.randomUUID(), GenerationJob.Type.CANDIDATES)));
		AtomicInteger started = new AtomicInteger();
		CountDownLatch release = new CountDownLatch(1);
		doAnswer(inv -> {
			if (started.incrementAndGet() > 1) {
				release.await(5, TimeUnit.SECONDS);
			}
			return null; // 첫 작업만 바로 끝난다
		}).when(processor).generateCandidates(any());

		worker.poll();
		Thread.sleep(200);
		worker.poll();
		Thread.sleep(200);

		assertThat(started.get()).isEqualTo(GenerationWorker.CONCURRENCY + 1);
		release.countDown();
	}

	@Test
	void 대기_작업이_없으면_자리를_돌려준다() throws Exception {
		when(jobs.lockNextQueued()).thenReturn(Optional.empty());

		worker.poll();
		worker.poll();

		Mockito.verify(jobs, Mockito.times(2)).lockNextQueued();
	}

	/** 실제 트랜잭션 없이 콜백만 실행 */
	@Test
	void AI_를_쓸_수_없으면_재시도하지_않고_바로_실패시키고_관리자에게_알린다() throws Exception {
		GenerationJob job = GenerationJob.queue(UUID.randomUUID(), GenerationJob.Type.CANDIDATES);
		when(jobs.lockNextQueued()).thenReturn(Optional.of(job), Optional.empty());
		when(jobs.findById(any())).thenReturn(Optional.of(job));
		doThrow(new AiUnavailableException(402)).when(processor).generateCandidates(job.getCharacterId());

		worker.poll();
		Thread.sleep(300);

		assertThat(job.getStatus()).isEqualTo(GenerationJob.Status.FAILED); // 첫 시도에서 바로 (3번 재시도하지 않는다)
		assertThat(job.getAttempts()).isEqualTo(1);
		Mockito.verify(processor).giveUp(job.getCharacterId(), FailureReason.AI_UNAVAILABLE);
		assertThat(aiHealth.problem()).isPresent();
	}

	@Test
	void 생성이_한_번이라도_성공하면_관리자_경고를_내린다() throws Exception {
		aiHealth.unavailable(402);
		GenerationJob job = GenerationJob.queue(UUID.randomUUID(), GenerationJob.Type.CANDIDATES);
		when(jobs.lockNextQueued()).thenReturn(Optional.of(job), Optional.empty());
		when(jobs.findById(any())).thenReturn(Optional.of(job));

		worker.poll();
		Thread.sleep(300);

		assertThat(aiHealth.problem()).isEmpty();
	}

	private static class DirectTransactionTemplate extends TransactionTemplate {
		@Override
		public <T> T execute(TransactionCallback<T> action) {
			return action.doInTransaction(mock(TransactionStatus.class));
		}
	}
}
