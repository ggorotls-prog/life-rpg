-- 일정 체크리스트(2026-12-15 룡 「추천대로」): 일정을 누르면 그 일정에서 할 일 목록 + 할 일마다 메모.
-- 할 일은 업무 기록 work_tasks에 그대로 쌓는다(마감 = 일정 날짜, 메모 = work_tasks.memo). 어느 일정의 할 일인지만 이 표에 둔다.
-- event_key = 일정 제목 + '|' + 일정 시작 날짜(KST). 「이번 일정에만」(룡 답 4번 ①): 매주 같은 이름이어도 날짜가 다르면 다른 목록.
create table if not exists rpg_event_tasks (
  task_id uuid primary key references work_tasks(id) on delete cascade,
  member_id uuid not null references work_members(id) on delete cascade,
  event_key text not null,
  created_at timestamptz not null default now()
);
create index if not exists rpg_event_tasks_key on rpg_event_tasks(member_id, event_key);
alter table rpg_event_tasks enable row level security;   -- 정책 없음: 아래 함수(security definer)로만 읽고 쓴다

-- 일정 몇 개의 「끝냄/전체」 수(첫 화면 일정 줄의 칩)
create or replace function rpg_event_counts(p_token text, p_keys text[]) returns json
language plpgsql stable security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token);
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  return coalesce((select json_object_agg(k, json_build_array(d, n)) from (
    select e.event_key k, count(*) filter (where t.status = '완료') d, count(*) n
      from rpg_event_tasks e join work_tasks t on t.id = e.task_id
     where e.member_id = w.id and e.event_key = any(p_keys) and t.status in ('할 일', '완료')
     group by e.event_key) x), '{}'::json);
end $$;

-- 한 일정의 할 일 목록(적은 순서대로)
create or replace function rpg_event_list(p_token text, p_key text) returns json
language plpgsql stable security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token);
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  return coalesce((select json_agg(json_build_object('id', t.id, 'title', t.title, 'memo', coalesce(t.memo, ''), 'done', t.status = '완료') order by e.created_at)
    from rpg_event_tasks e join work_tasks t on t.id = e.task_id
   where e.member_id = w.id and e.event_key = p_key and t.status in ('할 일', '완료')), '[]'::json);
end $$;

-- 일정에 할 일 더하기: 내가 나에게 준 할 일, 마감 = 일정 날짜
create or replace function rpg_event_add(p_token text, p_key text, p_title text, p_due date) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); v_owner uuid; v_id uuid;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  if coalesce(trim(p_title), '') = '' then return json_build_object('error', '할 일을 적어 주세요'); end if;
  if coalesce(p_key, '') = '' then return json_build_object('error', '일정을 찾지 못했어요'); end if;
  -- owner_id(업무 기록 계정)는 내가 나에게 준 최근 할 일과 같게
  select owner_id into v_owner from work_tasks where assigned_by = w.name and assignee = w.name and owner_id is not null order by created_at desc limit 1;
  insert into work_tasks (owner_id, title, assignee, assigned_by, status, due)
    values (v_owner, left(trim(p_title), 300), w.name, w.name, '할 일', p_due) returning id into v_id;
  insert into rpg_event_tasks (task_id, member_id, event_key) values (v_id, w.id, p_key);
  return json_build_object('ok', true, 'id', v_id);
end $$;

-- 체크 / 체크 풀기(일정 창에서만. 내가 나에게 준 할 일만)
create or replace function rpg_event_check(p_token text, p_id uuid, p_done boolean) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); n int;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  update work_tasks set status = case when p_done then '완료' else '할 일' end,
         done_at = case when p_done then (now() at time zone 'Asia/Seoul')::date else null end, updated_at = now()
   where id = p_id and assignee = w.name and assigned_by = w.name and status in ('할 일', '완료')
     and exists (select 1 from rpg_event_tasks e where e.task_id = p_id and e.member_id = w.id);
  get diagnostics n = row_count;
  if n = 0 then return json_build_object('error', '이미 바뀌었거나 내 할 일이 아니에요'); end if;
  return json_build_object('ok', true);
end $$;

-- 할 일 메모 고치기(내가 나에게 준 할 일만)
create or replace function rpg_task_memo(p_token text, p_id uuid, p_memo text) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); n int;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  update work_tasks set memo = nullif(left(coalesce(p_memo, ''), 5000), ''), updated_at = now()
   where id = p_id and assignee = w.name and assigned_by = w.name;
  get diagnostics n = row_count;
  if n = 0 then return json_build_object('error', '내 할 일이 아니에요'); end if;
  return json_build_object('ok', true);
end $$;

revoke all on function rpg_event_counts(text, text[]), rpg_event_list(text, text), rpg_event_add(text, text, text, date),
  rpg_event_check(text, uuid, boolean), rpg_task_memo(text, uuid, text) from public;
grant execute on function rpg_event_counts(text, text[]), rpg_event_list(text, text), rpg_event_add(text, text, text, date),
  rpg_event_check(text, uuid, boolean), rpg_task_memo(text, uuid, text) to anon;

-- 급히 적기 → 「할 일로 옮기기」: 내가 나에게 준 할 일, 마감 = 오늘(날짜 없는 「적어 둔 일」로 두면 /fix가 Claude 세션으로 보내므로 날짜를 넣는다)
create or replace function rpg_task_add(p_token text, p_title text, p_due date) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); v_owner uuid; v_id uuid;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  if coalesce(trim(p_title), '') = '' then return json_build_object('error', '할 일을 적어 주세요'); end if;
  select owner_id into v_owner from work_tasks where assigned_by = w.name and assignee = w.name and owner_id is not null order by created_at desc limit 1;
  insert into work_tasks (owner_id, title, assignee, assigned_by, status, due)
    values (v_owner, left(trim(p_title), 300), w.name, w.name, '할 일', coalesce(p_due, (now() at time zone 'Asia/Seoul')::date)) returning id into v_id;
  return json_build_object('ok', true, 'id', v_id);
end $$;
revoke all on function rpg_task_add(text, text, date) from public;
grant execute on function rpg_task_add(text, text, date) to anon;

-- 2026-12-15 룡 「일정 안에 들어가 있는 할 일은 오늘 할 일에 안 보이게」: rpg_home 할 일마다 'ev'(일정 할 일이면 true)를 더함.
-- 바꾼 곳은 tasks 칸 한 줄뿐: 'requester', t.assigned_by, 'ev', exists(select 1 from rpg_event_tasks e where e.task_id=t.id)
-- 아래가 DB에 적용한 함수 전체.
create or replace function public.rpg_home(p_token text) returns json
language plpgsql stable security definer set search_path to 'public', 'extensions' as $function$
declare w work_members := rpg_member(p_token); m life_members; kst date := (now() at time zone 'Asia/Seoul')::date; d life_days;
begin
  select * into m from life_members where work_member_id=w.id limit 1;
  if m.id is not null then select * into d from life_days where member_id=m.id and day=life_today(); end if;
  return json_build_object(
    'today', kst, 'name', w.name,
    'health', case when m.id is null then null else json_build_object(
      'day', life_today(), 'wake', to_char(d.wake_time,'HH24:MI'), 'bed', to_char(d.bed_time,'HH24:MI'),
      'condition', d.condition, 'need', life_need(m)) end,
    'tasks', coalesce((select json_agg(json_build_object('id',t.id,'title',t.title,'due',t.due,'company',t.company,'important',t.important,
        'remind', to_char(t.remind_at at time zone 'Asia/Seoul','YYYY-MM-DD HH24:MI'), 'requester', t.assigned_by, 'ev', exists(select 1 from rpg_event_tasks e where e.task_id=t.id))
        order by t.due nulls last, t.created_at)
      from work_tasks t where t.assignee=w.name and t.status='할 일'), '[]'::json),
    -- 확인할 일: 내가 맡긴 일 중 상대가 「다 했어요」한 것(업무 기록 위젯과 같은 기준)
    'to_check', (select count(*) from work_tasks where assigned_by=w.name and assignee<>w.name and status='다 했어요'),
    'tasks_done_today', (select count(*) from work_tasks where assignee=w.name and status='완료' and done_at=kst
        and coalesce(memo,'') not like '%⚡%' and coalesce(memo,'') not like '%🛠%'),
    'books', coalesce((select json_agg(json_build_object('id',b.id,'name',b.name) order by b.created_at)
      from fin_books b join fin_book_members bm on bm.book_id=b.id where bm.work_member_id=w.id), '[]'::json),
    'items', coalesce((select json_agg(json_build_object('id',i.id,'book',i.book_id,'kind',i.kind,'bucket',i.bucket,'middle',i.middle,
        'detail',i.detail,'area',i.area,'n',(select count(*) from fin_entries e where e.item_id=i.id and e.deleted_at is null and e.entry_date>kst-90))
        order by i.sort)
      from fin_items i where i.active and exists (select 1 from fin_scopes s where s.work_member_id=w.id and s.book_id=i.book_id and s.area=i.area)), '[]'::json),
    'fin_today', (select count(*) from fin_entries where created_by=w.id and deleted_at is null and (created_at at time zone 'Asia/Seoul')::date=kst),
    'spirit_today', coalesce((select json_agg(distinct kind) from spirit_records where written_by=w.name and record_date=kst), '[]'::json)
  );
end $function$;
