-- 정원 단상 위 신랑·신부 말풍선 멘트 (관리자 화면에서 각 1개, 비우면 기본 멘트만)
-- 길이 상한(40자)은 GuestbookService.MAX_COUPLE_MESSAGE_LENGTH 가 검사하고, 컬럼은 여유 있게 둔다
alter table guestbook add column groom_message varchar(100);
alter table guestbook add column bride_message varchar(100);
