// Invoke only after the separate summarizer has produced shareable text.
// This adapter runs on that trusted server. Never embed the secret in an APK.
export async function uploadSummary({day,area,summary,eventId}, {endpoint,secret}){
  if(!endpoint?.startsWith('https://')||!secret||typeof summary!=='string'||!summary.trim())throw Error('요약 설정을 확인해 주세요')
  const response=await fetch(endpoint,{
    method:'POST',redirect:'error',
    headers:{Authorization:'Bearer '+secret,'Content-Type':'application/json'},
    body:JSON.stringify({action:'create',type:'record',data:{date:day,area,body:summary,source:eventId}})
  })
  if(!response.ok)throw Error('요약 저장 실패 '+response.status)
  return response.json()
}
