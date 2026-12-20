-- 급히 적기 🕒: 날짜·시간을 골라 할 일로(2026-12-20 룡 「급히적고 시간아이콘 누르면 시간추가가능하도록」).
-- p_remind가 있으면 due = 그날(서울), remind_at = 그 시각. 옛 앱(p_no_due·p_due)은 그대로 된다. migration rpg_task_add_remind.
drop function if exists public.rpg_task_add(text, text, date, boolean);
create or replace function public.rpg_task_add(p_token text, p_title text, p_due date default null, p_no_due boolean default false, p_remind timestamptz default null)
returns json language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare w work_members := rpg_member(p_token); v_owner uuid; v_id uuid;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  if coalesce(trim(p_title), '') = '' then return json_build_object('error', '할 일을 적어 주세요'); end if;
  if p_remind is not null and (p_remind < now() - interval '1 day' or p_remind > now() + interval '2 years') then return json_build_object('error', '그 시간은 넣을 수 없어요. 다시 골라 주세요'); end if;
  select owner_id into v_owner from work_tasks where assigned_by = w.name and assignee = w.name and owner_id is not null order by created_at desc limit 1;
  insert into work_tasks (owner_id, title, assignee, assigned_by, status, due, remind_at)
  values (v_owner, left(trim(p_title), 300), w.name, w.name, '할 일',
          case when p_remind is not null then (p_remind at time zone 'Asia/Seoul')::date
               when p_no_due then null else coalesce(p_due, (now() at time zone 'Asia/Seoul')::date) end,
          p_remind)
  returning id into v_id;
  return json_build_object('ok', true, 'id', v_id);
end $function$;
revoke all on function public.rpg_task_add(text, text, date, boolean, timestamptz) from public;
grant execute on function public.rpg_task_add(text, text, date, boolean, timestamptz) to anon;
notify pgrst, 'reload schema';
