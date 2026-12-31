// No Android OAuth client in an unsigned/configuration-free build.
import {auth} from '../shared/firebase-config.js'
import {signInWithEmailAndPassword} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js'
export {auth}
export async function login(email,password){
  if(!email)throw Error('테스트 APK는 이메일 로그인을 사용하세요.')
  return (await signInWithEmailAndPassword(auth,email,password)).user
}
