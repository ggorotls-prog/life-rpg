-- 2026-12-15 룡: 「통독 체크표를 성경으로. 틈날 때 앱으로 읽고, 종이책은 따로 체크. 둘이 같이 간다」
-- 「독수는 종이·앱 같이 가니 완료하면 1독씩 올라가는 걸로」
-- ① 지금 통독(kind 통독) = 종이책 진도. 그대로 둔다.
-- ② 앱 성경 진도 = kind 앱통독(passage '책 장'). 범위는 종이책과 같이 시편·잠언 뺀 1,008장(시편·잠언은 아침에 따로 읽음).
-- ③ 몇 독(rpg_players.bible_rounds)은 둘이 함께 쓴다. 종이든 앱이든 한 바퀴를 끝내면 +1, 끝낸 쪽만 창세기로 돌아간다.
--    rpg_bible_rounds.track = 종이/앱 으로 어느 쪽이 끝났는지 남긴다.
-- ④ 인터넷이 없을 때 누른 체크는 나중에 올라오므로 p_day(누른 날)를 받는다. 오늘부터 7일 전까지만 받는다.
-- DB에는 마이그레이션 app_bible_track 으로 적용함.

alter table rpg_players add column if not exists app_bible_started date;
alter table rpg_players add column if not exists app_bible_started_at timestamptz;
alter table rpg_bible_rounds add column if not exists track text not null default '종이';

create or replace function public.app_bible_cur(p rpg_players, s spirit_records) returns boolean
language sql immutable set search_path to 'public' as $$
  select s.record_date >= coalesce(p.app_bible_started, '-infinity'::date)
     and (p.app_bible_started_at is null or s.created_at > p.app_bible_started_at)
$$;
revoke all on function public.app_bible_cur(rpg_players, spirit_records) from public, anon, authenticated;

create or replace function public.bible_state(p_member uuid)
 returns json language plpgsql stable security definer set search_path to 'public','extensions'
as $function$
declare w work_members; kst date := (now() at time zone 'Asia/Seoul')::date; p rpg_players;
begin
  select * into w from work_members where id = p_member;
  if w.id is null then return json_build_object('error','없는 사람이에요'); end if;
  select * into p from rpg_players where work_member_id = w.id;
  return json_build_object(
    'read', coalesce((select json_agg(distinct s.passage) from spirit_records s where s.owner_id=w.owner_id and s.kind='통독' and rpg_bible_cur(p, s)), '[]'::json),
    'today', (select count(*) from spirit_records where owner_id=w.owner_id and kind='통독' and record_date=kst and title not like '%(이전 통독 옮겨 적음)'),
    'rounds', coalesce(p.bible_rounds, 0),
    'started', p.bible_started,
    'app', json_build_object(
      'read', coalesce((select json_agg(distinct s.passage) from spirit_records s where s.owner_id=w.owner_id and s.kind='앱통독' and app_bible_cur(p, s)), '[]'::json),
      'today', (select count(*) from spirit_records where owner_id=w.owner_id and kind='앱통독' and record_date=kst),
      'started', p.app_bible_started),
    'done', coalesce((select json_agg(json_build_object('round', round, 'started', started, 'finished', finished, 'track', track) order by round desc)
                        from rpg_bible_rounds where work_member_id = w.id), '[]'::json));
end $function$;

create or replace function public.bible_app_toggle(p_member uuid, p_ref text, p_on boolean, p_player boolean default false, p_day date default null)
 returns json language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare w work_members; kst date := (now() at time zone 'Asia/Seoul')::date; r text := btrim(coalesce(p_ref,'')); p rpg_players; n int; d date;
begin
  select * into w from work_members where id = p_member;
  if w.id is null then return json_build_object('error','없는 사람이에요'); end if;
  if r !~ '^\S+ \d{1,3}$' then return json_build_object('error','장 이름이 이상해요'); end if;
  d := case when p_day between kst - 7 and kst then p_day else kst end;
  if p_player then insert into rpg_players(work_member_id) values (w.id) on conflict do nothing; end if;
  select * into p from rpg_players where work_member_id = w.id;
  if p_on then
    if not exists (select 1 from spirit_records s where s.owner_id=w.owner_id and s.kind='앱통독' and s.passage=r and app_bible_cur(p, s)) then
      insert into spirit_records(title,kind,record_date,written_by,owner_id,status,passage)
      values (d||' 앱 성경 '||r,'앱통독',d,w.name,w.owner_id,'완료',r);
    end if;
  else
    delete from spirit_records s where s.owner_id=w.owner_id and s.kind='앱통독' and s.passage=r and app_bible_cur(p, s);
    return json_build_object('ok',true);
  end if;
  if p.work_member_id is null then return json_build_object('ok',true); end if;
  if p.app_bible_started is null then update rpg_players set app_bible_started = d where work_member_id = w.id; end if;
  select count(distinct s.passage) into n from spirit_records s where s.owner_id=w.owner_id and s.kind='앱통독' and app_bible_cur(p, s);
  if n >= 1008 then
    insert into rpg_bible_rounds(work_member_id, round, started, finished, track) values (w.id, coalesce(p.bible_rounds,0) + 1, coalesce(p.app_bible_started, d), kst, '앱');
    update rpg_players set bible_rounds = coalesce(bible_rounds,0) + 1, app_bible_started = kst, app_bible_started_at = now() where work_member_id = w.id;
    return json_build_object('ok', true, 'finished', coalesce(p.bible_rounds,0) + 1);
  end if;
  return json_build_object('ok',true);
end $function$;

revoke execute on function public.bible_app_toggle(uuid, text, boolean, boolean, date) from public, anon, authenticated;
grant execute on function public.bible_app_toggle(uuid, text, boolean, boolean, date) to service_role;

-- (rpg_bible_app_toggle은 같은 날 지움 → 아래 ④)

-- ── 같은 날 고침(프로그래머 점검) · DB 마이그레이션 app_bible_track_fixes 로 적용함 ──
-- ① bible_chapter_ok(ref): 책 이름·장 수까지 본다(시편·잠언 뺀 1,008장 표). bible_toggle·bible_app_toggle 둘 다 꼴 검사 대신 이것을 쓴다(없는 장으로 몇 독이 부풀지 않게).
-- ② bible_app_toggle: 날짜 d := greatest(d, app_bible_started) — 인터넷 없이 모아 둔 지난 날짜 체크가 이번 바퀴에서 빠지지 않게.
-- ③ 두 함수 모두 rpg_players 줄을 for update로 잠그고, rpg_bible_rounds에 unique(work_member_id, round) — 종이·앱이 동시에 끝나도 두 번 세지 않게. bible_toggle은 끝낸 바퀴에 track '종이'를 적는다.
-- ④ rpg_bible_app_toggle은 지웠다(RPG 화면은 「읽기」로 영성 기록 화면을 연다. 안 쓰는 anon 함수를 남기지 않는다).
-- 위 ①~④가 반영된 함수 전문은 DB에 있다: select pg_get_functiondef('bible_app_toggle(uuid,text,boolean,boolean,date)'::regprocedure);
