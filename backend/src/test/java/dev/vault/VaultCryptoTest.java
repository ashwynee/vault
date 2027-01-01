package dev.vault;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;
class VaultCryptoTest {
 @Test void authenticatedEncryptionRoundTripAndTamper() throws Exception {
    byte[] salt=VaultCrypto.random(16),key=VaultCrypto.derive("synthetic-long-passphrase".toCharArray(),salt);
    byte[] input="SYNTHETIC RECORD secret marker".getBytes(StandardCharsets.UTF_8);
    byte[] a=VaultCrypto.encrypt(input,key,salt),b=VaultCrypto.encrypt(input,key,salt);
    assertFalse(Arrays.equals(a,b));assertArrayEquals(input,VaultCrypto.decrypt(a,key));assertArrayEquals(salt,VaultCrypto.salt(a));
    a[a.length-1]^=1;assertThrows(GeneralSecurityException.class,()->VaultCrypto.decrypt(a,key));
    byte[] wrong=VaultCrypto.derive("different-synthetic-passphrase".toCharArray(),salt);
    assertThrows(GeneralSecurityException.class,()->VaultCrypto.decrypt(b,wrong));
    b[7]^=1;assertThrows(GeneralSecurityException.class,()->VaultCrypto.decrypt(b,key));
 }
}
