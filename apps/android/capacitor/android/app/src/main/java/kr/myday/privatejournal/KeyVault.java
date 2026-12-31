package kr.myday.privatejournal;

import android.content.Context;
import android.security.keystore.*;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;

public final class KeyVault {
    private static final String ALIAS="oroti.gemini.v1";
    private static javax.crypto.SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias(ALIAS)) {
            KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();
        }
        return (javax.crypto.SecretKey)ks.getKey(ALIAS,null);
    }
    public static void set(Context c,String text) throws Exception {set(c,"key",text);}
    public static String get(Context c) throws Exception {return get(c,"key");}
    /** Gemini key encrypted with the Android Keystore. */
    public static void set(Context c,String slot,String text) throws Exception {
        var prefs=JournalSession.prefs(c,"secret");
        if(text.isBlank()) { if(!prefs.edit().remove(slot).commit()) throw new Exception("키를 지우지 못했어요.");return; }
        if(text.length()>512||!text.matches("[A-Za-z0-9_-]+"))throw new IllegalArgumentException("API 키 형식을 확인해 주세요.");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        String value=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(text.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
        if(!prefs.edit().putString(slot,value).commit())throw new Exception("키를 저장하지 못했어요.");
    }
    public static String get(Context c,String slot) throws Exception {
        String value=JournalSession.prefs(c,"secret").getString(slot,"");if(value.isEmpty())return "";
        String[] parts=value.split(":");Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }
}
