package dev.vault;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class VaultStoreTest {
 @TempDir Path home;
 @Test void encryptedLifecycleAndBackupRestore() throws Exception {
    var mapper=new ObjectMapper();
    var fields=new VaultStore.Fields("Fictional transcript","Education","Transcript","", "SYNTHETIC NOTE",List.of());
    byte[] payload="SYNTHETIC TRANSCRIPT FOR TEST ONLY".getBytes(StandardCharsets.UTF_8);
    byte[] backup;
    String id;
    try(var store=new VaultStore(mapper,home.resolve("original"))){
        assertFalse(store.status().initialized());assertThrows(IllegalStateException.class,()->store.list("",""));
        store.create("synthetic test passphrase",new byte[32]);
        id=store.add(fields,payload,true).id();
        assertEquals(1,store.list("test only","").size());
        assertThrows(IllegalArgumentException.class,()->store.add(fields,payload,true));
        assertArrayEquals(payload,store.download(id));
        backup=store.backup();
        assertFalse(new String(backup,StandardCharsets.ISO_8859_1).contains("SYNTHETIC TRANSCRIPT"));
        assertFalse(new String(backup,StandardCharsets.ISO_8859_1).contains("Fictional transcript"));
        store.lock();assertFalse(store.status().unlocked());
        assertThrows(IllegalStateException.class,()->store.download(id));
        store.unlock("synthetic test passphrase",new byte[32]);assertArrayEquals(payload,store.download(id));
        store.delete(id);assertEquals(0,store.status().count());
    }
    try(var restored=new VaultStore(mapper,home.resolve("restored"))){
        restored.restore("synthetic test passphrase",backup,new byte[32]);assertFalse(restored.status().unlocked());
        restored.unlock("synthetic test passphrase",new byte[32]);assertArrayEquals(payload,restored.download(id));
        assertThrows(IllegalStateException.class,()->restored.restore("synthetic test passphrase",backup,new byte[32]));
    }
 }
 @Test void wrongPasswordDoesNotUnlock() throws Exception {
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("wrong"))){
        store.create("synthetic test passphrase",new byte[32]);store.lock();
        assertThrows(GeneralSecurityException.class,()->store.unlock("a different passphrase",new byte[32]));
        assertFalse(store.status().unlocked());
    }
 }
 @Test void relationshipsClassificationAndValidation() throws Exception {
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("links"))){
        store.create("synthetic test passphrase",new byte[32]);
        var a=store.add(new VaultStore.Fields("Sample transcript","","","","",List.of()),"Transcript synthetic".getBytes(StandardCharsets.UTF_8),true);
        assertEquals("Transcript",a.type());assertEquals("Education",a.category());
        var b=store.add(new VaultStore.Fields("Sample resume","","","","",List.of(a.id())),"Resume fictional".getBytes(StandardCharsets.UTF_8),true);
        assertEquals(List.of(a.id()),b.relatedIds());
        assertTrue(store.checklists().getFirst().requirements().stream().anyMatch(r->r.type().equals("Resume")&&r.available()));
        store.delete(a.id());assertTrue(store.detail(b.id()).document().relatedIds().isEmpty());
        assertThrows(IllegalArgumentException.class,()->store.add(new VaultStore.Fields("Bad","","","bad-date","",List.of()),"More fictional data".getBytes(StandardCharsets.UTF_8),false));
    }
 }
 @Test void newSessionAndMandatoryExtraction() throws Exception {
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("session"))){
        store.create("synthetic test passphrase",new byte[32]);String first=store.sessionToken();
        assertTrue(store.validSession(first));assertFalse(store.statusFor(null).unlocked());
        store.unlock("synthetic test passphrase",new byte[32]);String second=store.sessionToken();
        assertNotEquals(first,second);assertFalse(store.validSession(first));assertTrue(store.validSession(second));
        var f=new VaultStore.Fields("Test note","Other","Other","","",List.of());
        var doc=store.add(f,"Synthetic readable text".getBytes(StandardCharsets.UTF_8),false);
        assertEquals("Synthetic readable text",store.detail(doc.id()).text());
        assertThrows(IllegalArgumentException.class,()->store.add(f,"   ".getBytes(StandardCharsets.UTF_8),false));
        assertEquals("Synthetic readable text",store.preview(doc.id(),1).text());
        store.lock();assertFalse(store.validSession(second));
    }
 }
 @Test void legacySnapshotRemainsReadable() throws Exception {
    Path dir=home.resolve("legacy");Files.createDirectories(dir);
    var mapper=new ObjectMapper();
    var legacy=new VaultStore.Entry(java.util.UUID.randomUUID().toString(),"Legacy fictional note","Other","Other","TXT","","","","skipped","0".repeat(64),"Legacy synthetic text".getBytes(StandardCharsets.UTF_8),"2027-01-01T00:00:00Z",List.of(),List.of());
    byte[] salt=VaultCrypto.random(16),key=VaultCrypto.derive("synthetic test passphrase".toCharArray(),salt);
    var oldTree=mapper.valueToTree(new VaultStore.Snapshot(List.of(legacy))); ((com.fasterxml.jackson.databind.node.ObjectNode)oldTree.get("documents").get(0)).remove("tags");
    Files.write(dir.resolve("vault.bin"),VaultCrypto.encrypt(mapper.writeValueAsBytes(oldTree),key,salt));VaultCrypto.wipe(key);
    try(var store=new VaultStore(mapper,dir)){
        store.unlock("synthetic test passphrase",null);
        assertFalse(store.status().keyFileRequired());
        assertEquals("skipped",store.detail(legacy.id()).document().extraction());
        assertEquals("Legacy synthetic text",store.reextract(legacy.id()).text());
        assertArrayEquals(legacy.data(),store.download(legacy.id()));
        var custom=store.update(legacy.id(),new VaultStore.Fields("Legacy fictional note","Other","Rank card","","",List.of(),List.of("Admission","admission","College")));
        assertEquals("Rank card",custom.type());assertEquals(List.of("Admission","College"),custom.tags());
        assertEquals(1,store.list("college","").size());
        store.enableKeyFile("synthetic test passphrase",new byte[32]);
        assertTrue(store.status().keyFileRequired());store.lock();
        assertThrows(Exception.class,()->store.unlock("synthetic test passphrase",null));
    }
    try(var store=new VaultStore(mapper,dir)){
        byte[] wrong=new byte[32];wrong[0]=1;
        assertThrows(GeneralSecurityException.class,()->store.unlock("synthetic test passphrase",wrong));
    }
    try(var store=new VaultStore(mapper,dir)){
        store.unlock("synthetic test passphrase",new byte[32]);
        assertEquals(List.of("Admission","College"),store.detail(legacy.id()).document().tags());
        assertArrayEquals(legacy.data(),store.download(legacy.id()));
    }
 }
}
