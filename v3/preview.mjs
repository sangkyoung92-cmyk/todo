// Local practice copy with no external scripts, account or network requests.
import {readFileSync,writeFileSync} from 'node:fs'
const readFile=name=>readFileSync(new URL(name,import.meta.url),'utf8')
const script=['backend/model.mjs','data.mjs','views.mjs','forms.mjs','app.mjs'].map(file=>readFile(file)
  .replace(/^import .*$/gm,'').replace(/^export /gm,'')
  .replace(/async function connect\(\)[\s\S]*?async function read\(\)/,'async function read()')
  .replace(/const api=.*/,"const api=''")
).join('\n')
const html=readFile('index.html').replace('<link rel="stylesheet" href="style.css">','<style>'+readFile('style.css')+'</style>')
  .replace('<script type="module" src="app.mjs"></script>',()=>'<script type="module">'+script+'</script>')
writeFileSync(process.argv[2]||'preview.html',html)
