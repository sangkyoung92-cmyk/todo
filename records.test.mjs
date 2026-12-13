import assert from 'node:assert/strict';
import { questionLink, newCode } from './packages/shared/question-link.js';
import { scheduleRecords } from './apps/android/capacitor/www/src/record-data.js';
import { todayKey } from './packages/shared/date-utils.js';

const date=todayKey();
const state={todos:[{id:'a',text:'보고서'},{id:'b',area:'life',text:'장보기'}],
  scheduleEntries:[{date,todoId:'a'},{date,todoId:'b',done:true},{date:'2001-01-01',todoId:'b'}],
  dateNotes:{[date]:{text:'업무 메모'},['life-'+date]:{text:'일상 메모'}}};
const life=scheduleRecords(state,7,'life',true);
assert.equal(life.length,2);
assert.ok(life[0].text.includes('완료 체크'));
assert.ok(life[1].text==='일상 메모');
assert.equal(scheduleRecords(state).length,2);
assert.deepEqual(scheduleRecords(state,30,'work').map(r=>r.kind),['업무']);
const code=newCode(), web=await questionLink('test',code), phone=await questionLink('test',code.toLowerCase());
const expires=Date.now()+100000;
assert.equal(web.reference,phone.reference);
assert.ok(!web.reference.includes(code));
const question=await web.seal('question',{question:'지난 주에 뭘 했어?'},expires);
assert.ok(!JSON.stringify(question).includes('지난 주'));
assert.equal((await phone.open('question',question)).value.question,'지난 주에 뭘 했어?');
const answer=await phone.seal('answer','장보기 완료 [1]',expires);
assert.equal((await web.open('answer',answer)).value,'장보기 완료 [1]');
await assert.rejects(web.open('question',answer));
const other=await questionLink('different',code);
await assert.rejects(other.open('answer',answer));
await assert.rejects(web.open('answer',await phone.seal('answer','expired',Date.now()-1)));
console.log('PASS · date, categories, memo scope, code, encryption, account isolation, expiry');
