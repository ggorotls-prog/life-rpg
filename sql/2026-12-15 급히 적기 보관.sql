-- 급히 적기 보관(2026-12-15 룡 「급히 적은 것도 현장에서 나온 일, 내가 놓친 일일 수 있어 추후에 쓸 수 있다」 · 「db에 남겨」)
-- 화면 목록은 폰 안(rpg_quick)에서 그대로 빠르게 쓰고, 적은 것·지운 것·할 일로 옮긴 것을 모두 이 표에 남긴다. 지워도 줄은 남는다(상태만 바뀜).
create table if not exists rpg_quick_notes (
  member_id uuid not null references work_members(id) on delete cascade,
  client_id text not null,                 -- 폰에서 만든 id(같은 것을 두 번 보내도 한 줄)
  body text not null,
  state text not null default '열림' check (state in ('열림', '지움', '할 일로 옮김')),
  written_at timestamptz not null,         -- 폰에서 적은 때
  closed_at timestamptz,                   -- 지우거나 옮긴 때
  task_id uuid references work_tasks(id) on delete set null,
  updated_at timestamptz not null default now(),
  primary key (member_id, client_id)
);
alter table rpg_quick_notes enable row level security;   -- 정책 없음: 아래 함수로만 쓴다

-- 폰이 모아 둔 바뀜을 한 번에 올린다. p_items = [{id, t, w(적은 때 ms), s(상태), c(닫은 때 ms|null), task(uuid|null)}]
create or replace function rpg_quick_sync(p_token text, p_items json) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); x json; n int := 0;
begin
  if json_array_length(coalesce(p_items, '[]'::json)) > 1000 then return json_build_object('error', '한 번에 너무 많아요'); end if;
  for x in select * from json_array_elements(coalesce(p_items, '[]'::json)) loop
    if coalesce(x->>'id', '') = '' or coalesce(trim(x->>'t'), '') = '' then continue; end if;
    begin   -- 한 줄이 틀려도(숫자·시각·uuid 꼴) 그 줄만 건너뛴다. 큐 전체가 막히지 않게(점검 🟡)
    insert into rpg_quick_notes (member_id, client_id, body, state, written_at, closed_at, task_id)
    values (w.id, left(x->>'id', 40), left(x->>'t', 2000),
            case when x->>'s' in ('지움', '할 일로 옮김') then x->>'s' else '열림' end,
            to_timestamp(coalesce((x->>'w')::bigint, (extract(epoch from now())*1000)::bigint) / 1000.0),
            case when x->>'c' is null then null else to_timestamp((x->>'c')::bigint / 1000.0) end,
            (select id from work_tasks where id = nullif(x->>'task', '')::uuid and assignee = w.name))
    on conflict (member_id, client_id) do update
      set state = excluded.state, closed_at = excluded.closed_at,
          task_id = coalesce(excluded.task_id, rpg_quick_notes.task_id), updated_at = now();
    n := n + 1;
    exception when others then null;
    end;
  end loop;
  return json_build_object('ok', true, 'n', n);
end $$;
revoke all on function rpg_quick_sync(text, json) from public;
grant execute on function rpg_quick_sync(text, json) to anon;

-- 일정 체크리스트에서 할 일 지우기(룡 「일정 안에서 만든 일도 지울 수 있게」): 업무 기록에서 「취소」로 바꾼다(줄은 남음). 내가 나에게 준, 일정에서 만든 할 일만
create or replace function rpg_event_del(p_token text, p_id uuid) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); n int;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  update work_tasks set status = '취소', updated_at = now()
   where id = p_id and assignee = w.name and assigned_by = w.name and status in ('할 일', '완료')
     and exists (select 1 from rpg_event_tasks e where e.task_id = p_id and e.member_id = w.id);
  get diagnostics n = row_count;
  if n = 0 then return json_build_object('error', '이미 바뀌었거나 내 할 일이 아니에요'); end if;
  return json_build_object('ok', true);
end $$;
revoke all on function rpg_event_del(text, uuid) from public;
grant execute on function rpg_event_del(text, uuid) to anon;
