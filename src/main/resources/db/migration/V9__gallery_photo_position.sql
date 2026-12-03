-- 웨딩 갤러리 사진 순서 (관리자가 바꿀 수 있다). 하객 화면은 position 이 작은 사진부터 보여 준다
alter table gallery_photo add column position int;

-- 이미 올린 사진은 지금까지처럼 올린 순서(id) 대로 1, 2, 3 …
update gallery_photo p
set position = ordered.n
from (select id, row_number() over (partition by guestbook_id order by id) as n from gallery_photo) ordered
where p.id = ordered.id;

alter table gallery_photo alter column position set not null;
alter table gallery_photo alter column position set default 0;

drop index if exists gallery_photo_guestbook_idx;
create index gallery_photo_guestbook_idx on gallery_photo (guestbook_id, position, id);
