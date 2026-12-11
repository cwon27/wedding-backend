package com.wedding.guestbook.generation;

/** 걷기 시트가 정지 그림과 다른 점 (SheetCheck). 관리자 화면의 "확인 필요" 표시에 쓴다 */
public enum SheetIssue {
	/** 칸마다 머리·얼굴 크기가 다르다 */
	FACE_SIZE,
	/** 정지 그림에 있던 옷 색이 사라진 칸이 있다 */
	CLOTHES_COLOR,
	/** 몸 안쪽에 구멍이 난 칸이 있다 */
	HOLES
}
