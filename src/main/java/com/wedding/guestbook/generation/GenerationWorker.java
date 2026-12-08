package com.wedding.guestbook.generation;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.wedding.guestbook.character.CharacterGenerationProcessor;
import com.wedding.guestbook.character.FailureReason;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 대기열 워커. 일정 간격으로 대기 작업을 꺼내 이미지를 생성한다.
 * 작업을 꺼내는 트랜잭션과 생성(오래 걸림)을 분리해서, AI 호출 중에 DB 잠금을 잡고 있지 않게 한다.
 *
 * <p>동시에 CONCURRENCY 개까지 처리한다. 하나씩만 하면 식장에서 여러 명이 동시에 만들 때 뒷사람이 앞사람들을 다 기다리고
 * (한 작업 약 30초), 무제한이면 2K 그림 처리 메모리(작업당 100~200MB)로 서버가 버티지 못한다.
 * 자리가 다 차면 새 하객을 받지 않는다 (CharacterService.busy → 하객 화면이 만들기 창 대신 "잠시 후" 안내).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GenerationWorker {

	public static final int CONCURRENCY = 3;

	private final GenerationJobRepository jobs;
	private final CharacterGenerationProcessor processor;
	private final TransactionTemplate tx;
	/** 가상 스레드 실행기 (GenerationConfig). AI 응답을 기다리는 동안 OS 스레드를 붙잡지 않는다 */
	private final ExecutorService generationExecutor;
	/** AI 를 쓸 수 없는 상태를 관리자 현황에 알린다 */
	private final AiHealth aiHealth;
	/** 남은 처리 자리. 작업을 꺼내기 전에 하나 받고, 작업이 끝나면(성공·실패 모두) 돌려준다 */
	private final Semaphore slots = new Semaphore(CONCURRENCY);

	/** 이전 실행이 끝나고 worker-delay 뒤 또 실행. 빈자리만큼 작업을 꺼내 백그라운드로 처리하고 바로 돌아온다 */
	@Scheduled(fixedDelayString = "${app.generation.worker-delay}")
	public void poll() {
		while (slots.tryAcquire()) {
			GenerationJob job = tx.execute(status -> jobs.lockNextQueued().map(j -> {
				j.start();
				return j;
			}).orElse(null));
			if (job == null) {
				slots.release();
				return;
			}
			generationExecutor.execute(() -> {
				try {
					process(job);
				}
				finally {
					slots.release();
				}
			});
		}
	}

	private void process(GenerationJob job) {
		try {
			switch (job.getType()) {
				case CANDIDATES -> processor.generateCandidates(job.getCharacterId());
				case SPRITE -> processor.generateSpriteSheet(job.getCharacterId());
			}
			tx.executeWithoutResult(status -> jobs.findById(job.getId()).ifPresent(GenerationJob::finish));
			aiHealth.ok(); // 생성이 됐으면 AI 는 쓸 수 있다 (충전·설정이 끝났다) → 관리자 경고를 내린다
			log.info("생성 완료 job={} type={} character={}", job.getId(), job.getType(), job.getCharacterId());
		}
		catch (RuntimeException e) {
			// 사진 거절·AI 사용 불가(크레딧 소진 등)는 다시 해도 소용없어서 재시도하지 않는다. 그 밖의 오류는 일시적일 수 있어 재시도
			boolean rejected = e instanceof PhotoRejectedException;
			boolean unavailable = e instanceof AiUnavailableException;
			if (e instanceof AiUnavailableException u) {
				aiHealth.unavailable(u.getHttpStatus());
			}
			// 오류 객체(e)를 통째로 찍지 않는다: 외부 API 오류 본문에 하객 사진 Base64 가 섞여 올 수 있다 (ErrorSummary)
			String summary = ErrorSummary.of(e);
			log.warn("생성 작업 실패 job={} attempt={} rejected={} error={}", job.getId(), job.getAttempts(), rejected, summary);
			boolean gaveUp = Boolean.TRUE.equals(tx.execute(status -> jobs.findById(job.getId()).map(j -> {
				if (rejected || unavailable) {
					j.reject(summary); // 바로 FAILED
				}
				else {
					j.fail(summary);
				}
				return j.isFailed();
			}).orElse(false)));
			if (gaveUp) {
				FailureReason reason = rejected ? FailureReason.PHOTO_REJECTED
						: unavailable ? FailureReason.AI_UNAVAILABLE : FailureReason.SERVICE_ERROR;
				processor.giveUp(job.getCharacterId(), reason);
			}
		}
	}
}
