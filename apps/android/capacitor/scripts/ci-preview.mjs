// Disposable checkout only. Exclude native Google services on config-free CI.
import {readFileSync,writeFileSync,existsSync} from 'node:fs'
if(process.env.GITHUB_ACTIONS!=='true'||existsSync('android/app/google-services.json'))throw Error('CI preview only')
const config=JSON.parse(readFileSync('capacitor.config.json','utf8'))
config.includePlugins=[]
writeFileSync('capacitor.config.json',JSON.stringify(config))
const main='android/app/src/main/java/com/sangkyoung/todo/companion/MainActivity.java'
writeFileSync(main,readFileSync(main,'utf8').replace(/^.*(?:io\.capawesome|registerPlugin\(Firebase).*$/gm,''))
const strings='android/app/src/main/res/values/strings.xml'
writeFileSync(strings,readFileSync(strings,'utf8').replaceAll('정리노트','정리노트 3 테스트'))
