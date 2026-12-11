-- 걷기 시트 자동 검사 결과 (SheetIssue 이름을 쉼표로 이은 값, 예: FACE_SIZE,HOLES). null 이면 문제 없음.
-- 관리자 화면에 "확인 필요" 로 보여 준다. 하객용 응답에는 싣지 않는다
alter table guest_character add column sprite_issues varchar(100);
