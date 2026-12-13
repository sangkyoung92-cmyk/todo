// Only ciphertext is written to the account. The one-time code stays on the two devices.
const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const bytes = s => new TextEncoder().encode(s);
const encode = data => {
  let text = '';
  for (const n of new Uint8Array(data)) text += String.fromCharCode(n);
  return btoa(text);
};
const decode = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));

export function newCode() {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), n => alphabet[n % 32]).join('');
}

export async function questionLink(uid, input) {
  const code = input.toUpperCase().replace(/[\s-]/g, '');
  if (!uid || code.length !== 16 || [...code].some(c => !alphabet.includes(c))) throw Error('PC의 16자리 코드를 확인해 주세요.');
  const material = await crypto.subtle.importKey('raw', bytes(code), 'PBKDF2', false, ['deriveBits']);
  const bits = new Uint8Array(await crypto.subtle.deriveBits({
    name:'PBKDF2', hash:'SHA-256', iterations:210000, salt:bytes('myday-v1/' + uid)
  }, material, 384));
  const key = await crypto.subtle.importKey('raw', bits.slice(0,32), 'AES-GCM', false, ['encrypt','decrypt']);
  const id = Array.from(bits.slice(32), b => b.toString(16).padStart(2,'0')).join('');
  return {
    reference: 'users/' + uid + '/data/ask-' + id,
    async seal(type, value, expires) {
      const iv = crypto.getRandomValues(new Uint8Array(12));
      const encrypted = await crypto.subtle.encrypt({ name:'AES-GCM', iv, additionalData:bytes(type) }, key, bytes(JSON.stringify({ value, expires })));
      return { type, iv:encode(iv), payload:encode(encrypted) };
    },
    async open(type, doc) {
      if (doc?.type !== type || !doc.payload || doc.payload.length > 180000) throw Error('코드와 로그인 계정을 확인해 주세요.');
      const raw = await crypto.subtle.decrypt({ name:'AES-GCM', iv:decode(doc.iv), additionalData:bytes(type) },key,decode(doc.payload));
      const data = JSON.parse(new TextDecoder().decode(raw));
      if (!Number.isFinite(data.expires) || data.expires < Date.now()) throw Error('시간이 지났어요. PC에서 다시 질문해 주세요.');
      return data;
    }
  };
}
