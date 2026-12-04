package com.wedding.guestbook.generation;

import java.util.regex.Pattern;

import org.springframework.web.client.RestClientResponseException;

/**
 * 생성 실패를 로그와 DB(generation_job.error)에 남길 때 쓰는 짧은 요약.
 *
 * <p>하객 사진은 개인정보라 원본 파일뿐 아니라 로그·오류 기록에도 남으면 안 된다.
 * 오류 객체를 통째로 로그에 찍으면(스택트레이스 포함) 외부 API 오류 응답 본문이 그대로 남는데,
 * 그 안에 우리가 보낸 사진 Base64 가 섞여 올 수 있다. 그래서 오류 종류·HTTP 상태·메시지만 남기고,
 * 길게 이어진 Base64 는 지우고, 길이를 자른다.
 */
public final class ErrorSummary {

	public static final int MAX_LENGTH = 300;

	/** Base64 글자(영문, 숫자, + / = - _)가 100자 넘게 이어지면 그림 데이터로 본다. 보통 문장·오류 코드에는 이렇게 긴 덩어리가 없다 */
	private static final Pattern BASE64 = Pattern.compile("[A-Za-z0-9+/=_-]{100,}");

	private ErrorSummary() {
	}

	public static String of(Throwable error) {
		StringBuilder text = new StringBuilder();
		for (Throwable e = error; e != null && text.length() < MAX_LENGTH; e = e.getCause() == e ? null : e.getCause()) {
			if (!text.isEmpty()) {
				text.append(" ← ");
			}
			text.append(e.getClass().getSimpleName());
			if (e instanceof RestClientResponseException http) {
				text.append(" HTTP ").append(http.getStatusCode().value());
			}
			if (e.getMessage() != null) {
				text.append(": ").append(e.getMessage());
			}
		}
		String safe = BASE64.matcher(text).replaceAll("[Base64 생략]").replaceAll("\s+", " ");
		return safe.length() <= MAX_LENGTH ? safe : safe.substring(0, MAX_LENGTH - 1) + "…";
	}
}
