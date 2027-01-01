// Local practice copy with no external scripts, account or network requests.
import {readFileSync,writeFileSync} from 'node:fs'
const readFile=name=>readFileSync(new URL(name,import.meta.url),'utf8')
const script=['backend/model.mjs','data.mjs','haru.mjs','day-model.mjs','day.mjs','views.mjs','forms.mjs','quick.mjs','app.mjs'].map(file=>readFile(file)
  .replace(/ if\(a==='meeting'\)[\s\S]*?(?= if\(a==='newProject'\))/,'')
  .replace(/^import .*$/gm,'').replace(/^export /gm,'')
  .replace(/async function connect\([^)]*\)[\s\S]*?async function read\(\)/,'async function read()')
  .replace(/const api=.*/,"const api=''")
).join('\n')
if(/\b(import|fetch)\s*\(/.test(script)) throw Error('Standalone build contains external code')
const html=readFile('index.html').replace('<link rel="manifest" href="./manifest.webmanifest">','').replace(/<link[^>]*fonts\.g[^>]*>/g,'').replace('<head>',`<head><meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'none'; form-action 'none'">`).replace('<link rel="stylesheet" href="style.css">','<style>'+readFile('style.css')+'</style>')
  .replace('<link rel="stylesheet" href="day.css">','<style>'+readFile('day.css')+'</style>')
  .replace('<script type="module" src="app.mjs"></script>',()=>'<script type="module">'+script+'</script>')
writeFileSync(process.argv[2]||'preview.html',html)
