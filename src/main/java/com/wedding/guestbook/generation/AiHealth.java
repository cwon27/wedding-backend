package com.wedding.guestbook.generation;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.stereotype.Component;

/**
 * AI 를 쓸 수 없는 상태(크레딧 소진, API 키·권한 문제)를 기억했다가 관리자 현황에 알린다.
 * 워커가 AiUnavailableException 을 만나면 unavailable, 생성이 한 번이라도 성공하면 ok 로 내린다.
 * 서버 메모리에만 둔다 (서버 한 대, 다시 시작하면 다음 실패 때 다시 알게 된다).
 */
@Component
public class AiHealth {

	/** @param since 처음 알게 된 시각 (계속 실패해도 바뀌지 않는다) */
	public record Problem(String message, OffsetDateTime since) {
	}

	private final AtomicReference<Problem> problem = new AtomicReference<>();

	public void unavailable(int httpStatus) {
		String message = httpStatus == 402
				? "AI 크레딧이 떨어졌어요. Google AI Studio 에서 충전해 주세요. 그동안 하객 캐릭터를 만들 수 없어요."
				: "AI API 키나 권한에 문제가 있어요 (HTTP " + httpStatus + "). 서버 설정을 확인해 주세요.";
		problem.updateAndGet(current -> new Problem(message, current == null ? OffsetDateTime.now() : current.since()));
	}

	public void ok() {
		problem.set(null);
	}

	public Optional<Problem> problem() {
		return Optional.ofNullable(problem.get());
	}
}
