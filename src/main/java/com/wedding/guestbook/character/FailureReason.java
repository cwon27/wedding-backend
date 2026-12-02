package com.wedding.guestbook.character;

/** 캐릭터 만들기가 실패한 이유. 하객 화면이 이 값으로 안내 문구와 버튼을 고른다 (응답에서는 소문자) */
public enum FailureReason {
	/** AI 가 사진을 거절했다. 같은 사진으로는 안 되고 다른 사진이 필요하다 */
	PHOTO_REJECTED,
	/** 시간 초과, 요청 몰림, AI 서버 오류 등. 하객 잘못이 아니라 같은 사진으로 다시 시도할 수 있다 */
	SERVICE_ERROR
}
