-- 하객 상한: 처음에는 보수적으로 200명 (늘리려면 관리자 화면 대신 이 값을 바꾼다)
alter table guestbook alter column max_characters set default 200;
update guestbook set max_characters = 200;

-- 예식 정보 (관리자 화면에서 입력 → 하객 화면 "예식 정보")
alter table guestbook add column venue_name      varchar(100);
alter table guestbook add column venue_address   varchar(200);
alter table guestbook add column transit_subway  varchar(200);
alter table guestbook add column transit_bus     varchar(200);
alter table guestbook add column transit_parking varchar(200);
-- 계좌는 여러 개일 수 있어서 [{holder, bank, number}] 목록을 jsonb 로 둔다
alter table guestbook add column groom_accounts  jsonb not null default '[]';
alter table guestbook add column bride_accounts  jsonb not null default '[]';

-- 웨딩 갤러리 사진 (최대 20장, GuestbookService.MAX_GALLERY_PHOTOS)
create table gallery_photo (
    id           bigserial    primary key,
    guestbook_id bigint       not null references guestbook (id),
    image_key    varchar(255) not null,
    created_at   timestamptz  not null default now()
);
create index gallery_photo_guestbook_idx on gallery_photo (guestbook_id, id);
