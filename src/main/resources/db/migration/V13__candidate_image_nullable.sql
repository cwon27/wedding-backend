-- 보관 기간이 끝난 포트폴리오 비동의 캐릭터는 행을 DELETE 하지 않고(소프트 삭제) 내용만 비운다 (RetentionCleanup).
-- 후보 행도 남기고 그림 경로만 비우려고 image_key 에 빈 값을 허용한다
alter table character_candidate alter column image_key drop not null;
