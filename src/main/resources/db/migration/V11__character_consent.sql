-- 캐릭터 만들기 동의 (사진 고르기 화면의 체크박스)
-- consented_at: 필수 동의(개인정보 수집·이용, 국외 이전 — Google Gemini)를 한 시각. 이 기능 전에 만든 캐릭터는 null
-- portfolio_consent: 선택 동의(만든 캐릭터와 방명록 화면을 제작자 포트폴리오에 사용). 동의한 캐릭터만 포트폴리오에 쓴다
alter table guest_character add column consented_at timestamptz;
alter table guest_character add column portfolio_consent boolean not null default false;
