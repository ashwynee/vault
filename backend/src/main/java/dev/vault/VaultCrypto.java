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

/** Version 1 container: authenticated magic/version, salt, nonce, ciphertext/tag. */
final class VaultCrypto {
    private static final byte[] MAGIC = {'V','A','U','L','T',1};
    static final int SALT_BYTES=16, NONCE_BYTES=12, KEY_BYTES=32, HEADER=MAGIC.length+SALT_BYTES+NONCE_BYTES;
    private static final SecureRandom RNG=new SecureRandom();
    static byte[] random(int length) { byte[] b=new byte[length]; RNG.nextBytes(b); return b; }
    static byte[] derive(char[] password, byte[] salt) {
        byte[] key=new byte[KEY_BYTES];
        var params=new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
            .withMemoryAsKB(65536).withIterations(3).withParallelism(1).build();
        var generator=new Argon2BytesGenerator();
        generator.init(params);
        generator.generateBytes(password,key);
        return key;
    }
    static byte[] salt(byte[] data) throws GeneralSecurityException {
        if(data.length<HEADER+16 || !Arrays.equals(MAGIC,Arrays.copyOf(data,MAGIC.length))) throw new GeneralSecurityException("Invalid container");
        return Arrays.copyOfRange(data,MAGIC.length,MAGIC.length+SALT_BYTES);
    }
    static byte[] encrypt(byte[] plaintext, byte[] key, byte[] salt) throws GeneralSecurityException {
        byte[] nonce=random(NONCE_BYTES);
        byte[] header=ByteBuffer.allocate(HEADER).put(MAGIC).put(salt).put(nonce).array();
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(header);
        byte[] encrypted=cipher.doFinal(plaintext);
        return ByteBuffer.allocate(header.length+encrypted.length).put(header).put(encrypted).array();
    }
    static byte[] decrypt(byte[] data, byte[] key) throws GeneralSecurityException {
        salt(data);
        byte[] header=Arrays.copyOf(data,HEADER);
        byte[] nonce=Arrays.copyOfRange(header,HEADER-NONCE_BYTES,HEADER);
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(header);
        return cipher.doFinal(data,HEADER,data.length-HEADER);
    }
    static void wipe(byte[] b) { if(b!=null) Arrays.fill(b,(byte)0); }
}
