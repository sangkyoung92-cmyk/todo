import { cpSync, mkdirSync, rmSync, existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const projectRoot = resolve(__dirname, '..');
const repoRoot = resolve(projectRoot, '..', '..', '..');
const wwwDir = resolve(projectRoot, 'www');
const targetDir = resolve(wwwDir, 'shared');

mkdirSync(targetDir, { recursive: true });
rmSync(resolve(wwwDir, 'capacitor.js'), { force: true });

const copies = [
  ['packages/shared/date-utils.js', 'date-utils.js'],
  ['packages/shared/firebase-config.js', 'firebase-config.js'],
  ['packages/shared/schedule-state.js', 'schedule-state.js'],
  ['packages/shared/schedule-repository.js', 'schedule-repository.js'],
  ['packages/schedule-core/areas.js', 'areas.js'],
  ['packages/schedule-core/sections.js', 'sections.js'],
  ['packages/schedule-core/tasks.js', 'tasks.js'],
];

copies.forEach(([from, to]) => {
  cpSync(resolve(repoRoot, from), resolve(targetDir, to));
});

console.log('Prepared shared modules for the Android companion app.');

const journal=resolve(wwwDir,'v3')
mkdirSync(resolve(journal,'backend'),{recursive:true})
for(const file of ['index.html','style.css','journal.svg','manifest.webmanifest','app.mjs','data.mjs','forms.mjs','quick.mjs','views.mjs','meetings.mjs','haru.mjs','day.mjs','vault.mjs','sync-text.mjs','route.mjs','day-model.mjs','day.css','backend/model.mjs']){
  const raw=readFileSync(resolve(repoRoot,'v3',file),'utf8')
  writeFileSync(resolve(journal,file.replace(/\.mjs$/,'.js')),raw.replaceAll('.mjs','.js'))
}
const configured=existsSync(resolve(projectRoot,'android/app/google-services.json'))
cpSync(resolve(projectRoot,configured?'scripts/native-account.mjs':'scripts/preview-account.mjs'),resolve(journal,'account.js'))
if(!configured){
  const appFile=resolve(journal,'app.js')
  writeFileSync(appFile,readFileSync(appFile,'utf8')
    .replace("btn('login','Google 계정 연결','','primary')","'<small>테스트 APK · 기존 이메일 계정만 지원합니다. Google 로그인은 웹에서 이용해 주세요.</small>'")
    .replace('<a href="../index.html?legacy=1">이전 앱 열기</a>',''))
}

