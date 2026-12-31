import { cpSync, mkdirSync, rmSync } from 'node:fs';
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
  ['packages/schedule-core/sections.js', 'sections.js'],
  ['packages/schedule-core/tasks.js', 'tasks.js'],
];

copies.forEach(([from, to]) => {
  cpSync(resolve(repoRoot, from), resolve(targetDir, to));
});

console.log('Prepared shared modules for the Android companion app.');

const journal=resolve(wwwDir,'v3')
mkdirSync(resolve(journal,'backend'),{recursive:true})
for(const file of ['index.html','style.css','journal.svg','manifest.webmanifest','app.mjs','data.mjs','forms.mjs','views.mjs','meetings.mjs','backend/model.mjs']){
  cpSync(resolve(repoRoot,'v3',file),resolve(journal,file))
}
cpSync(resolve(projectRoot,'scripts/native-account.mjs'),resolve(journal,'account.mjs'))
