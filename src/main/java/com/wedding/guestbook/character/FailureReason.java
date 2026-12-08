package com.wedding.guestbook.character;

/** 캐릭터 만들기가 실패한 이유. 하객 화면이 이 값으로 안내 문구와 버튼을 고른다 (응답에서는 소문자) */
public enum FailureReason {
	/** AI 가 사진을 거절했다. 같은 사진으로는 안 되고 다른 사진이 필요하다 */
	PHOTO_REJECTED,
	/** 시간 초과, 요청 몰림, AI 서버 오류 등. 하객 잘못이 아니라 같은 사진으로 다시 시도할 수 있다 */
	SERVICE_ERROR,
	/**
	 * AI 를 지금 쓸 수 없다 (선불 크레딧 소진, API 키·권한 문제 — AiUnavailableException). 신랑·신부가 충전·설정해야 풀린다.
	 * 하객 잘못이 아니라서 다시 만들기 횟수를 깎지 않고, 횟수를 다 썼어도 다시 시도할 수 있다
	 */
	AI_UNAVAILABLE
}
