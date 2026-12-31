import {initializeApp} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js'
import {getAuth,GoogleAuthProvider,signInWithPopup,signInWithEmailAndPassword} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js'
import {firebaseConfig,auth as legacy} from '../packages/shared/firebase-config.js'

// Independent session so signing out here doesn't sign out the legacy app.
export const auth=getAuth(initializeApp(firebaseConfig,'journal-v3'))
export async function login(email,password,useExisting){
  if(useExisting){
    await legacy.authStateReady()
    if(!legacy.currentUser)throw Error('기존 로그인 정보가 없어요. Google 계정 연결을 이용해 주세요.')
    await auth.updateCurrentUser(legacy.currentUser)
    return auth.currentUser
  }
  const result=email?await signInWithEmailAndPassword(auth,email,password)
    :await signInWithPopup(auth,new GoogleAuthProvider())
  return result.user
}
