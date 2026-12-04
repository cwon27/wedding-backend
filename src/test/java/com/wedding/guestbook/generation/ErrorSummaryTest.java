package com.wedding.guestbook.generation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

/**
 * 생성 실패를 로그와 DB(generation_job.error)에 남길 때 사진(Base64)이 섞여 들어가지 않게 한다.
 * 사진은 개인정보라 원본 파일뿐 아니라 로그·오류 기록에도 남으면 안 된다.
 */
class ErrorSummaryTest {

	/** 사진 Base64 흉내: 길게 이어지는 Base64 글자 */
	private static final String PHOTO_BASE64 = "/9j/4AAQSkZJRgABAQAAAQABAAD" + "QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo".repeat(20) + "==";

	@Test
	void 오류_응답에_사진_Base64_가_섞여_와도_지운다() {
		String body = "{\"error\": {\"message\": \"Invalid value at 'input[1].data' (" + PHOTO_BASE64 + ")\"}}";
		// RestClient 의 기본 오류 처리(DefaultResponseErrorHandler)는 메시지에 응답 본문 앞부분을 붙인다: 400 Bad Request: "{...}"
		var error = new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Bad Request: \"" + body + "\"");

		String summary = ErrorSummary.of(error);

		assertThat(summary).doesNotContain("QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo").contains("400").contains("[Base64 생략]");
	}

	@Test
	void 원인으로_감싼_오류도_같이_지운다() {
		var cause = new IllegalArgumentException("data=" + PHOTO_BASE64);
		var error = new IllegalStateException("후보 1장 중 1장 실패: data=" + PHOTO_BASE64, cause);

		assertThat(ErrorSummary.of(error)).doesNotContain("QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo");
	}

	@Test
	void 너무_길면_자른다() {
		String summary = ErrorSummary.of(new IllegalStateException("x ".repeat(1000)));

		assertThat(summary.length()).isLessThanOrEqualTo(ErrorSummary.MAX_LENGTH);
	}

	@Test
	void 무슨_오류인지는_남긴다() {
		assertThat(ErrorSummary.of(new PhotoRejectedException("Gemini 응답에 이미지가 없습니다")))
				.contains("PhotoRejectedException").contains("Gemini 응답에 이미지가 없습니다");
	}
}
