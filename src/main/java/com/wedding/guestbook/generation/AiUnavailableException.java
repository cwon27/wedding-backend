package com.wedding.guestbook.generation;

/**
 * AI 를 지금 쓸 수 없다: 선불 크레딧 소진(402), API 키·권한 문제(401, 403).
 * 다시 해도 결과가 같아서 워커는 재시도하지 않고, 하객의 다시 만들기 횟수도 깎지 않는다 (하객 잘못이 아니다).
 * 관리자 현황에 "AI 크레딧(결제)을 확인해 주세요" 경고를 띄운다 (AiHealth).
 */
public class AiUnavailableException extends RuntimeException {

	private final int httpStatus;

	public AiUnavailableException(int httpStatus) {
		super("AI 사용 불가 (HTTP " + httpStatus + ")");
		this.httpStatus = httpStatus;
	}

	public int getHttpStatus() {
		return httpStatus;
	}
}
