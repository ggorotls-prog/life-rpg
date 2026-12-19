-- 급히 적기 → 하루 마무리(2026-12-19 룡 「하루마무리할때 급히할일에서 오늘 할일로 들어가야해」 · 「급히할일은 진짜 할일 메모장 같은곳이야. 날짜 기본은 없어」)
-- ① rpg_me가 이름을 돌려준다: 11-18 전에 로그인한 폰은 rpg_user(누구 계정인지)가 비어 급히 적기를 서버에 못 올렸다. 앱이 켤 때 채운다.
-- ② 하루 마무리(Claude)가 서버에서 「할 일로 옮김」·「지움」으로 닫은 줄을 폰이 받아 목록에서 지운다(rpg_quick_closed).
-- ③ 폰이 늦게 올린 「열림」이 서버에서 옮긴 줄을 다시 열지 않는다.

create or replace function public.rpg_me(p_token text) returns json
language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare w work_members := rpg_member(p_token); pl rpg_players;
begin
  insert into rpg_players(work_member_id) values (w.id) on conflict do nothing;
  select * into pl from rpg_players where work_member_id = w.id;
  return json_build_object(
    'name', w.name,
    'owner', pl.owner, 'rpg_only', pl.rpg_only, 'gender', pl.gender, 'version', rpg_consent_version(),
    'packs', coalesce((select json_object_agg(pack, status) from rpg_packs where work_member_id=w.id), '{}'::json),
    'consents', coalesce((select json_object_agg(item, agreed) from rpg_consent_now where work_member_id=w.id), '{}'::json),
    'need_consent', not rpg_agreed(w.id, '기본') or coalesce((select max(version) from rpg_consents where work_member_id=w.id and item='기본' and agreed), 0) < rpg_consent_version(),
    'pending', case when pl.owner then (select count(*) from rpg_join_requests where status='pending') + (select count(*) from rpg_packs where status='requested') else 0 end);
end $function$;

-- 지난 14일 안에 서버에서 닫힌 내 급히 적기 id(폰 목록에서 지울 것)
create or replace function public.rpg_quick_closed(p_token text) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token);
begin
  return coalesce((select json_agg(client_id) from rpg_quick_notes
    where member_id = w.id and state <> '열림' and closed_at > now() - interval '14 days'), '[]'::json);
end $$;
revoke all on function public.rpg_quick_closed(text) from public;
grant execute on function public.rpg_quick_closed(text) to anon;

create or replace function public.rpg_quick_sync(p_token text, p_items json) returns json
language plpgsql security definer set search_path = public, extensions as $$
declare w work_members := rpg_member(p_token); x json; n int := 0;
begin
  if json_array_length(coalesce(p_items, '[]'::json)) > 1000 then return json_build_object('error', '한 번에 너무 많아요'); end if;
  for x in select * from json_array_elements(coalesce(p_items, '[]'::json)) loop
    if coalesce(x->>'id', '') = '' or coalesce(trim(x->>'t'), '') = '' then continue; end if;
    begin
    insert into rpg_quick_notes (member_id, client_id, body, state, written_at, closed_at, task_id)
    values (w.id, left(x->>'id', 40), left(x->>'t', 2000),
            case when x->>'s' in ('지움', '할 일로 옮김') then x->>'s' else '열림' end,
            to_timestamp(coalesce((x->>'w')::bigint, (extract(epoch from now())*1000)::bigint) / 1000.0),
            case when x->>'c' is null then null else to_timestamp((x->>'c')::bigint / 1000.0) end,
            (select id from work_tasks where id = nullif(x->>'task', '')::uuid and assignee = w.name))
    on conflict (member_id, client_id) do update
      set state = excluded.state, closed_at = excluded.closed_at,
          task_id = coalesce(excluded.task_id, rpg_quick_notes.task_id), updated_at = now()
      where not (rpg_quick_notes.state = '할 일로 옮김' and excluded.state = '열림');   -- ③ 옮긴 줄은 다시 열지 않는다
    n := n + 1;
    exception when others then null;
    end;
  end loop;
  return json_build_object('ok', true, 'n', n);
end $$;
revoke all on function public.rpg_quick_sync(text, json) from public;
grant execute on function public.rpg_quick_sync(text, json) to anon;

-- ④ 급히 적기 → 는 날짜 없는 할 일로(2026-12-19 룡 「적어뒀다가 그냥 할일로 넣어야 하는 경우… 날짜 없이」): rpg_task_add에 p_no_due 칸(기본 false = 예전처럼 오늘). migration rpg_task_add_no_due.
