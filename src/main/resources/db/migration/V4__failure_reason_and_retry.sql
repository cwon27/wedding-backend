-- 실패 이유: 하객 화면이 "다른 사진으로" / "같은 사진으로 다시" 중 무엇을 보여줄지 고른다
--   PHOTO_REJECTED: AI 가 사진을 거절 (같은 사진으로는 안 됨)
--   SERVICE_ERROR : 시간 초과, AI 서버 오류 등 (같은 사진으로 다시 시도 가능)
alter table guest_character add column failure_reason varchar(30);

-- 실패한 뒤 다시 만들기를 쓴 횟수 (최대 2번, GuestCharacter.MAX_RETRIES)
alter table guest_character add column retry_count int not null default 0;
