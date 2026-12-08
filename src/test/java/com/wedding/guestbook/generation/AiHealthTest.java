package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 관리자 현황에 띄울 AI 경고: 처음 알게 된 시각을 지키고, 이유에 맞는 문구, 성공하면 내린다 */
class AiHealthTest {

	private final AiHealth health = new AiHealth();

	@Test
	void 크레딧_소진이면_충전하라고_알린다() {
		health.unavailable(402);

		assertThat(health.problem()).get().extracting(AiHealth.Problem::message).asString().contains("크레딧");
	}

	@Test
	void 키나_권한_문제면_키를_확인하라고_알린다() {
		health.unavailable(403);

		assertThat(health.problem()).get().extracting(AiHealth.Problem::message).asString().contains("API 키");
	}

	@Test
	void 계속_실패해도_처음_알게_된_시각을_지킨다() throws Exception {
		health.unavailable(402);
		var first = health.problem().orElseThrow().since();
		Thread.sleep(5);

		health.unavailable(402);

		assertThat(health.problem().orElseThrow().since()).isEqualTo(first);
	}

	@Test
	void 성공하면_경고를_내린다() {
		health.unavailable(402);

		health.ok();

		assertThat(health.problem()).isEmpty();
	}
}
