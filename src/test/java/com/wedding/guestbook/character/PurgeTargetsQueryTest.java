package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

/**
 * 5월 1일에 지울 대상 조회 조건. 실제 DB 테스트는 아직 없어서(CLAUDE.md Testing) 쿼리 문장에 두 조건이 다 들어 있는지만 확인한다.
 * 포트폴리오 비동의 OR 관리자 삭제 — 하나라도 빠지면 지워야 할 캐릭터가 남거나, 지우면 안 되는 캐릭터가 지워진다.
 */
class PurgeTargetsQueryTest {

	@Test
	void 포트폴리오_비동의_또는_관리자_삭제를_고른다() throws NoSuchMethodException {
		Method method = GuestCharacterRepository.class.getMethod("findPurgeTargets", Long.class);
		String jpql = method.getAnnotation(Query.class).value().replaceAll("\s+", " ");

		assertThat(jpql).contains("c.guestbookId = :guestbookId")
				.contains("c.portfolioConsent = false or c.deleted = true");
	}
}
