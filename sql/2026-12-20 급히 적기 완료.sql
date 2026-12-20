-- 급히 적기 ○ 체크 = 했음(완료). 지움과 나눈다(2026-12-20 룡 「기본창에선 할일체크만, 누르면 삭제·시간·할일보내기」). migration rpg_quick_notes_done.
alter table rpg_quick_notes drop constraint rpg_quick_notes_state_check;
alter table rpg_quick_notes add constraint rpg_quick_notes_state_check check (state = any (array['열림','지움','할 일로 옮김','완료']));
-- rpg_quick_sync: 받는 상태에 '완료'를 더함(case when x->>'s' in ('지움', '할 일로 옮김', '완료')). 나머지는 2026-12-19 판과 같다.
