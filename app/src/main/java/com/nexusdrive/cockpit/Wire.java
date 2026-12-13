package com.nexusdrive.cockpit;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
/** Shared 256-bit pairing key; authenticated, encrypted bounded frames. */
final class Wire {
 static final int PORT=38427, MAX=500_000;
 static final SecureRandom RNG=new SecureRandom();
 static String random(int n){byte[] b=new byte[n]; RNG.nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 static byte[] key(String s){byte[] b=Base64.getUrlDecoder().decode(s.trim());if(b.length!=32)throw new IllegalArgumentException("Geçersiz eşleşme anahtarı");return b;}
 static void send(DataOutputStream out,byte[] key,String plain) throws Exception {byte[] nonce=new byte[12];RNG.nextBytes(nonce);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));byte[] b=c.doFinal(plain.getBytes(StandardCharsets.UTF_8));if(b.length+12>MAX)throw new IOException("Frame too large");synchronized(out){out.writeInt(b.length+12);out.write(nonce);out.write(b);out.flush();}}
 static String read(DataInputStream in,byte[] key)throws Exception{int n=in.readInt();if(n<28||n>MAX)throw new IOException("Invalid frame");byte[] nonce=new byte[12],b=new byte[n-12];in.readFully(nonce);in.readFully(b);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));return new String(c.doFinal(b),StandardCharsets.UTF_8);}
}
