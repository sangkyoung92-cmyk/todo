import {initializeApp} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js'
import {getAuth,GoogleAuthProvider,signInWithPopup,signInWithEmailAndPassword} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js'
import {firebaseConfig} from '../packages/shared/firebase-config.js'

// Independent session so signing out here doesn't sign out the legacy app.
export const auth=getAuth(initializeApp(firebaseConfig,'journal-v3'))
export async function login(email,password){
  const result=email?await signInWithEmailAndPassword(auth,email,password)
    :await signInWithPopup(auth,new GoogleAuthProvider())
  return result.user
}
