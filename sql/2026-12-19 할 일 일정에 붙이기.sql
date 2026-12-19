-- 할 일을 일정에 붙이기(2026-12-19 룡 「추천대로」: 캘린더 일정에 연결된 할 일은 오늘 할 일에 따로 띄우지 말고 다음 일정 줄에 완료/전체로).
-- ① rpg_home 할 일의 'ev'를 참/거짓 → 붙은 일정 열쇠(없으면 null)로. 옛 앱은 글자도 「참」으로 읽어 그대로 돈다.
--    새 앱은 화면에 그 일정 줄이 있을 때만 오늘 할 일에서 뺀다(끝난 일정의 못 한 일은 다시 오늘 할 일·지난 할 일에 나온다).
do $$
declare d text;
begin
  select pg_get_functiondef('rpg_home(text)'::regprocedure) into d;
  if position('''ev'', exists(select 1 from rpg_event_tasks e where e.task_id=t.id)' in d) = 0 then
    raise notice 'rpg_home: 이미 바뀌었거나 꼴이 다름 — 건너뜀'; return;
  end if;
  d := replace(d, '''ev'', exists(select 1 from rpg_event_tasks e where e.task_id=t.id)',
                  '''ev'', (select e.event_key from rpg_event_tasks e where e.task_id=t.id)');
  execute d;
end $$;

-- ② 있는 할 일을 일정에 붙이기 / 떼기(내가 나에게 준 할 일만). p_key가 비면 뗀다.
create or replace function rpg_event_link(p_token text, p_id uuid, p_key text) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token);
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  if not exists (select 1 from work_tasks where id = p_id and assignee = w.name and assigned_by = w.name and status in ('할 일', '완료')) then
    return json_build_object('error', '내 할 일이 아니에요');
  end if;
  if coalesce(p_key, '') = '' then
    delete from rpg_event_tasks where task_id = p_id and member_id = w.id;
  else
    if length(p_key) > 320 or p_key !~ '\|\d{4}-\d{2}-\d{2}$' then return json_build_object('error', '일정을 찾지 못했어요'); end if;
    insert into rpg_event_tasks (task_id, member_id, event_key) values (p_id, w.id, p_key)
      on conflict (task_id) do update set event_key = excluded.event_key, member_id = excluded.member_id;
  end if;
  return json_build_object('ok', true);
end $$;
revoke all on function rpg_event_link(text, uuid, text) from public;
grant execute on function rpg_event_link(text, uuid, text) to anon;
