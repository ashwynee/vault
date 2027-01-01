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
        store.create("synthetic test passphrase");
        id=store.add(fields,payload,true).id();
        assertEquals(1,store.list("test only","").size());
        assertThrows(IllegalArgumentException.class,()->store.add(fields,payload,true));
        assertArrayEquals(payload,store.download(id));
        backup=store.backup();
        assertFalse(new String(backup,StandardCharsets.ISO_8859_1).contains("SYNTHETIC TRANSCRIPT"));
        assertFalse(new String(backup,StandardCharsets.ISO_8859_1).contains("Fictional transcript"));
        store.lock();assertFalse(store.status().unlocked());
        assertThrows(IllegalStateException.class,()->store.download(id));
        store.unlock("synthetic test passphrase");assertArrayEquals(payload,store.download(id));
        store.delete(id);assertEquals(0,store.status().count());
    }
    try(var restored=new VaultStore(mapper,home.resolve("restored"))){
        restored.restore("synthetic test passphrase",backup);assertFalse(restored.status().unlocked());
        restored.unlock("synthetic test passphrase");assertArrayEquals(payload,restored.download(id));
        assertThrows(IllegalStateException.class,()->restored.restore("synthetic test passphrase",backup));
    }
 }
 @Test void wrongPasswordDoesNotUnlock() throws Exception {
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("wrong"))){
        store.create("synthetic test passphrase");store.lock();
        assertThrows(GeneralSecurityException.class,()->store.unlock("a different passphrase"));
        assertFalse(store.status().unlocked());
    }
 }
 @Test void relationshipsClassificationAndValidation() throws Exception {
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("links"))){
        store.create("synthetic test passphrase");
        var a=store.add(new VaultStore.Fields("Sample transcript","","","","",List.of()),"Transcript synthetic".getBytes(StandardCharsets.UTF_8),true);
        assertEquals("Transcript",a.type());assertEquals("Education",a.category());
        var b=store.add(new VaultStore.Fields("Sample resume","","","","",List.of(a.id())),"Resume fictional".getBytes(StandardCharsets.UTF_8),true);
        assertEquals(List.of(a.id()),b.relatedIds());
        assertTrue(store.checklists().getFirst().requirements().stream().anyMatch(r->r.type().equals("Resume")&&r.available()));
        store.delete(a.id());assertTrue(store.detail(b.id()).document().relatedIds().isEmpty());
        assertThrows(IllegalArgumentException.class,()->store.add(new VaultStore.Fields("Bad","","","bad-date","",List.of()),"More fictional data".getBytes(StandardCharsets.UTF_8),false));
    }
 }
}
