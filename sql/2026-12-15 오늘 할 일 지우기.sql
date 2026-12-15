-- 첫 화면 오늘 할 일에서 지우기(2026-12-15 룡 「오늘 할 일에서도 누르면 삭제」): 내가 나에게 쓴 할 일만 「취소」로(지우지 않고 남김).
-- p_undo = 방금(2분 안) 지운 것을 「할 일」로 되돌리기. 업무 확장팩이 열린 사람만.
create or replace function public.rpg_task_del(p_token text, p_id uuid, p_undo boolean default false) returns json
language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare w work_members := rpg_member(p_token); n int;
begin
  perform rpg_need_pack(w.id, '{"업무"}'::text[]);
  if p_undo then
    update work_tasks set status = '할 일', updated_at = now()
     where id = p_id and assignee = w.name and assigned_by = w.name and status = '취소' and updated_at > now() - interval '2 minutes';
  else
    update work_tasks set status = '취소', updated_at = now()
     where id = p_id and assignee = w.name and assigned_by = w.name and status = '할 일';
  end if;
  get diagnostics n = row_count;
  if n = 0 then return json_build_object('error', '이미 바뀌었거나 내 할 일이 아니에요'); end if;
  return json_build_object('ok', true);
end $function$;
revoke all on function public.rpg_task_del(text, uuid, boolean) from public, authenticated;
grant execute on function public.rpg_task_del(text, uuid, boolean) to anon;
