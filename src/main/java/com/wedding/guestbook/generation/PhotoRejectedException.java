package com.wedding.guestbook.generation;

/**
 * AI 가 이 사진으로는 만들 수 없다고 거절했다 (안전 정책 등).
 * 같은 사진으로 다시 해도 결과가 같아서, 워커는 이 예외면 재시도하지 않는다 (재시도는 돈만 든다).
 * 하객에게는 "다른 사진으로 다시 만들어 주세요" 를 보여 준다.
 */
public class PhotoRejectedException extends RuntimeException {

	public PhotoRejectedException(String message) {
		super(message);
	}
}
