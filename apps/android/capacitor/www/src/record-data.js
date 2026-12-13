import { toDateKey, todayKey } from '../shared/date-utils.js';
import { areaOf } from '../shared/areas.js';

function startDate(days) {
  const start = new Date();
  start.setDate(start.getDate() - days + 1);
  return toDateKey(start);
}

function recent(rows) {
  const result = [];
  let size = 0;
  for (const row of rows.sort((a,b) => b.date.localeCompare(a.date))) {
    size += JSON.stringify(row).length + 1;
    if (size > 115000 || result.length >= 1100) break;
    result.push(row);
  }
  return result;
}

export function scheduleRecords(state, days = 90, area = 'all', memos = false) {
  const start = startDate(days), end = todayKey(), rows = [];
  const todos = new Map(state.todos.map(t => [t.id,t]));
  const included = category => area === 'all' || area === category;
  const scheduled = new Set();
  for (const entry of state.scheduleEntries) {
    const task = todos.get(entry.todoId);
    if (!task || !included(areaOf(task))) continue;
    scheduled.add(task.id);
    if (!(entry.date >= start && entry.date <= end)) continue;
    const done = entry.completedAt && !isNaN(Date.parse(entry.completedAt)) ? toDateKey(new Date(entry.completedAt)) : '';
    const status = entry.done ? '완료 체크' + (done ? ' '+done : '') : '예정 · 미체크';
    rows.push({date:entry.date, kind:areaOf(task)==='life'?'일상':'업무',text:(status+' · '+task.text).slice(0,480)});
  }
  for (const task of todos.values()) {
    if (!included(areaOf(task)) || scheduled.has(task.id) || !task.done || !task.completedAt) continue;
    const date = toDateKey(new Date(task.completedAt));
    if (date >= start && date <= end) rows.push({date,kind:areaOf(task)==='life'?'일상':'업무',text:('완료 체크 · '+task.text).slice(0,480)});
  }
  if (memos) for (const [key,note] of Object.entries(state.dateNotes || {})) {
    const date = key.replace(/^life-/, '');
    if (date < start || date > end || !included(key.startsWith('life-') ? 'life' : 'work')) continue;
    const text = String(note?.text || (typeof note==='string'?note:'')).trim();
    if (text) rows.push({date,kind:'날짜 메모',text:text.slice(0,900)});
  }
  return recent(rows);
}

export function withNotes(rows, snapshots, days, question) {
  const start=startDate(days), end=todayKey();
  const terms=question.toLowerCase().split(/\s+/).filter(s=>s.length>=2);
  for (const {data:note} of snapshots) {
    if (!note || note.deletedAt || isNaN(Date.parse(note.updatedAt || note.createdAt))) continue;
    const date=toDateKey(new Date(note.updatedAt || note.createdAt));
    if (date<start || date>end) continue;
    const template=document.createElement('template');
    template.innerHTML=String(note.content || '');
    template.content.querySelectorAll('script,style,iframe,object').forEach(node=>node.remove());
    const body=template.content.textContent.replace(/\s+/g,' ').trim();
    const match=terms.map(t=>body.toLowerCase().indexOf(t)).find(i=>i>=0) ?? 0;
    const from=Math.max(0,match-200);
    const text='수정일 기준 · '+String(note.title || '제목 없음').slice(0,100)+' · '+body.slice(from,from+750);
    rows.push({date,kind:'노트',text});
  }
  return recent(rows);
}
