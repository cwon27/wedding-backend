-- 다시 만들기 기능 제거: 후보는 사진을 올릴 때 한 번만 만든다 (character_candidate.round 는 항상 0)
alter table guest_character drop column regen_count;

-- 사진 없이 고르는 기본 캐릭터 (FEMALE | MALE). 사진으로 AI 가 만든 캐릭터는 null
alter table guest_character add column preset varchar(10);
