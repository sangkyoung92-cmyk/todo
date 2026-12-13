import { doc, setDoc, deleteDoc, onSnapshot } from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js';
import { db, auth } from '../firebase-config.js';
import { newCode, questionLink } from '../../packages/shared/question-link.js';

export function installRecordQuestions(getArea) {
  const el = id => document.getElementById('records-'+id);
  const box=el('box'), form=el('form'), output=el('result'), submit=el('submit');
  let active;
  function stop() {
    const current=active;
    active=null;
    current?.unsubscribe?.();
    clearTimeout(current?.timer);
    if(current?.ref) deleteDoc(current.ref).catch(()=>{});
    submit.disabled=false;
  }
  el('open').onclick=()=>{
    if (!auth.currentUser) return;
    el('area').value=getArea();
    box.showModal();
  };
  el('close').onclick=()=>box.close();
  box.onclose=()=>{stop();form.reset();output.textContent='';};
  form.onsubmit=async event=>{
    event.preventDefault();
    const uid=auth.currentUser?.uid;
    const question=el('question').value.trim();
    if (!uid || !question || active) return;
    const request={question,area:el('area').value,days:Number(el('days').value),
      journal:el('journal').checked,health:el('health').checked,notes:el('notes').checked};
    const current=active={};
    submit.disabled=true;
    output.textContent='질문을 암호화하고 있어요…';
    const fail=()=>{
      if (active!==current) return;
      stop();
      output.textContent='질문을 연결하지 못했어요. 인터넷과 정리노트 계정 권한을 확인하세요.';
    };
    const expires=Date.now()+600000;
    current.timer=setTimeout(()=>{
      if (active===current) {stop();output.textContent='10분이 지났어요. 다시 질문해 주세요.';}
    },600000);
    try {
      const code=newCode();
      const link=await questionLink(uid,code);
      const packet=await link.seal('question',request,expires);
      if (active!==current || auth.currentUser?.uid!==uid) return;
      current.ref=doc(db,link.reference);
      await setDoc(current.ref,packet);
      if (active!==current) return;
      output.textContent='정리노트 앱 → 기록 AI → PC 질문에 답하기\n'+code.match(/.{4}/g).join('  ')+'\n10분 안에 입력하세요. 답이 올 때까지 이 창을 열어 두세요.';
      current.unsubscribe=onSnapshot(current.ref,async snapshot=>{
        if (snapshot.data()?.type!=='answer' || active!==current) return;
        try {
          const {value}=await link.open('answer',snapshot.data());
          if(active!==current || auth.currentUser?.uid!==uid) return;
          stop();
          output.textContent=value;
        } catch {fail();}
      },fail);
    } catch {fail();}
  };
  return ()=>{if(box.open)box.close();};
}
