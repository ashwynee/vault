package dev.vault;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/** Version 1 uses passphrase only; version 2 also requires a separate 32-byte secret. */
final class VaultCrypto {
    private static final byte[] PREFIX={'V','A','U','L','T'};
    static final int LEGACY=1, KEYFILE=2, SALT_BYTES=16, NONCE_BYTES=12, KEY_BYTES=32, HEADER=6+SALT_BYTES+NONCE_BYTES;
    private static final SecureRandom RNG=new SecureRandom();
    static byte[] random(int length){byte[] b=new byte[length];RNG.nextBytes(b);return b;}
    static int version(byte[] data)throws GeneralSecurityException{
        if(data.length<6||!Arrays.equals(PREFIX,Arrays.copyOf(data,5))||(data[5]!=LEGACY&&data[5]!=KEYFILE))throw new GeneralSecurityException("Invalid container");
        return data[5];
    }
    static byte[] derive(char[] password,byte[] salt){return derive(password,salt,null);}
    static byte[] derive(char[] password,byte[] salt,byte[] keyfile){
        byte[] key=new byte[KEY_BYTES];
        var builder=new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
            .withMemoryAsKB(65536).withIterations(3).withParallelism(1);
        if(keyfile!=null){if(keyfile.length!=KEY_BYTES)throw new IllegalArgumentException("Invalid Vault key file.");builder.withSecret(keyfile);}
        var params=builder.build();
        try{var generator=new Argon2BytesGenerator();generator.init(params);generator.generateBytes(password,key);return key;}
        finally{builder.clear();params.clear();}
    }
    static byte[] salt(byte[] data)throws GeneralSecurityException{
        version(data);if(data.length<HEADER+16)throw new GeneralSecurityException("Invalid container");
        return Arrays.copyOfRange(data,6,6+SALT_BYTES);
    }
    static byte[] encrypt(byte[] plaintext,byte[] key,byte[] salt)throws GeneralSecurityException{return encrypt(plaintext,key,salt,LEGACY);}
    static byte[] encrypt(byte[] plaintext,byte[] key,byte[] salt,int version)throws GeneralSecurityException{
        if(version!=LEGACY&&version!=KEYFILE)throw new GeneralSecurityException("Invalid container");
        byte[] nonce=random(NONCE_BYTES);
        byte[] header=ByteBuffer.allocate(HEADER).put(PREFIX).put((byte)version).put(salt).put(nonce).array();
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(header);
        byte[] encrypted=cipher.doFinal(plaintext);
        return ByteBuffer.allocate(header.length+encrypted.length).put(header).put(encrypted).array();
    }
    static byte[] decrypt(byte[] data,byte[] key)throws GeneralSecurityException{
        salt(data);byte[] header=Arrays.copyOf(data,HEADER);
        byte[] nonce=Arrays.copyOfRange(header,HEADER-NONCE_BYTES,HEADER);
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(header);return cipher.doFinal(data,HEADER,data.length-HEADER);
    }
    static void wipe(byte[] b){if(b!=null)Arrays.fill(b,(byte)0);}
}
