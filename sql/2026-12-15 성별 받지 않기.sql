-- 성별 받지 않기(2026-12-15 룡 「예, 고쳐」): 캐릭터(남·여 그림)를 뺐으므로 성별을 쓸 곳이 없다 → 모으지 않는다.
-- 1) 가입 신청 표의 성별 칸을 비워도 되게
alter table rpg_join_requests alter column gender drop not null;
-- 2) rpg_join_request: 성별 검사 줄을 빼고, 받은 p_gender는 저장하지 않는다(insert 값 = null). 인자 모양은 옛 앱 때문에 그대로.
create or replace function public.rpg_join_request(p_nick text, p_pw text, p_gender text, p_packs text[], p_consents text[])
 returns json language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare nick text := btrim(coalesce(p_nick,'')); bad text := life_pw_rule(p_pw); pk text; need text;
        packs text[] := array(select distinct x from unnest(coalesce(p_packs,'{}')) x);
        cons text[] := array(select distinct x from unnest(coalesce(p_consents,'{}')) x);
begin
  if char_length(nick) not between 2 and 12 then return json_build_object('error','닉네임은 2~12자로 적어 주세요.'); end if;
  if nick !~ '^[가-힣A-Za-z0-9]+$' then return json_build_object('error','닉네임은 한글·영어·숫자만 써 주세요.'); end if;
  if bad is not null then return json_build_object('error', bad); end if;
  -- 성별은 더 받지 않는다(2026-12-15 룡: 캐릭터를 뺐으니 쓸 곳이 없다). 옛 앱이 보내도 저장하지 않는다
  if coalesce(array_length(packs,1),0) = 0 then return json_build_object('error','쓸 기록을 하나 이상 골라 주세요.'); end if;
  if not packs <@ array['건강','재정','영성','업무'] then return json_build_object('error','고를 수 없는 기록이 있어요.'); end if;
  if not cons <@ array['기본','만14세','건강','건강_민감','재정','영성','영성_민감','업무','보고서_읽기','보고서_AI','보고서_민감'] then
    return json_build_object('error','동의 항목이 이상해요.'); end if;
  if not array['기본','만14세'] <@ cons then return json_build_object('error','필수 동의에 체크해 주세요.'); end if;
  foreach pk in array packs loop
    foreach need in array rpg_pack_needs(pk) loop
      if not need = any(cons) then return json_build_object('error', pk||' 기록 동의에 체크해 주세요.'); end if;
    end loop;
  end loop;
  if (select count(*) from rpg_join_requests where status='pending' and created_at > now() - interval '1 hour') >= 10 then
    return json_build_object('error','신청이 많아요. 잠시 뒤에 다시 해 주세요.'); end if;
  if rpg_name_taken(nick) then return json_build_object('error','이미 있는 닉네임이에요. 다른 이름으로 해 주세요.'); end if;
  insert into rpg_join_requests(nickname, pw_hash, gender, packs, consents, version)
    values (nick, crypt(p_pw, gen_salt('bf')), null, packs, to_jsonb(cons), rpg_consent_version());
  return json_build_object('ok', true);
end $function$;
-- 3) rpg_gender: 저장하지 않고, 옛 앱이 골라 보낸 값만 돌려준다(그 앱이 다시 묻지 않게)
create or replace function public.rpg_gender(p_token text, p_set text default null) returns json
language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare w work_members := rpg_member(p_token);
begin
  if p_set is not null then return json_build_object('gender', case when p_set in ('남','여') then p_set end); end if;
  return json_build_object('gender', (select gender from rpg_players where work_member_id=w.id));
end $function$;
-- 이미 저장된 성별(rpg_players.gender 2줄): 2026-12-15 룡 「예, 지워」 → 지움(남은 것 0건).
update rpg_players set gender = null where gender is not null;
-- 동의 글이 바뀌었지만(2026-12-15: 「계정과 캐릭터」 → 「계정」, 성별 뺌) rpg_consent_version()은 2 그대로: 올리면 앱이 기존 이용자에게 동의 창을 다시 띄운다. 모으는 것을 줄인 변경이라 다시 동의는 받지 않는다(법무팀 2026-12-15). 앱 안에서 한 번 알림.
