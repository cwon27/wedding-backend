-- 기본 캐릭터(여자/남자)를 없앴다. 사진으로만 만들고, 실패하면 다시 시도한다.
-- 실패 후 다시 시도 횟수도 2번 -> 5번으로 늘렸다 (GuestCharacter.MAX_RETRIES, 코드 상수라 DB 변경 없음).
alter table guest_character drop column preset;
