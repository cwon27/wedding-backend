-- 만들기 순서를 바꿨다: 사진 → 후보 고르기 → 이름·메시지 입력 (예시 방명록과 같은 흐름).
-- 사진을 올린 순간에는 이름과 메시지가 아직 없으므로 비어 있어도 되게 한다.
alter table guest_character alter column name drop not null;
alter table guest_character alter column dialogue drop not null;
