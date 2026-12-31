// Capacitor runs the shared screens against the native Firebase session.
const call=(method,args={})=>window.Capacitor.nativePromise('FirebaseAuthentication',method,args)
const wrap=user=>user&&({uid:user.uid,getIdToken:async()=>{
  const current=(await call('getCurrentUser')).user
  if(current?.uid!==user.uid)throw Error('계정이 변경됐어요. 다시 로그인해 주세요.')
  return (await call('getIdToken')).token
}})
export const auth={
  currentUser:null,
  async authStateReady(){this.currentUser=wrap((await call('getCurrentUser')).user)},
  async signOut(){
    if(this.currentUser&&window.Capacitor.isPluginAvailable('Haru')){
      await window.Capacitor.nativePromise('Haru','stop',{uid:this.currentUser.uid})
    }
    await call('signOut')
    this.currentUser=null
  }
}
export async function login(email,password){
  if(email)await call('signInWithEmailAndPassword',{email,password})
  else await call('signInWithGoogle',{useCredentialManager:false})
  await auth.authStateReady()
  if(!auth.currentUser)throw Error('로그인에 실패했습니다')
  return auth.currentUser
}
