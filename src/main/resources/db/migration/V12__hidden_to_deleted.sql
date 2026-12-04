-- 관리자 "숨기기" 를 "삭제" 로 바꿨다. 삭제한 캐릭터는 그림 파일·이름·메시지·기기 ID 를 지우고 행만 흔적으로 남긴다
-- (행까지 지우면 정원을 보고 있는 다른 하객 화면이 since 폴링으로 알아챌 수 없다). 같은 뜻의 칸이라 이름만 바꾼다
alter table guest_character rename column hidden to deleted;
