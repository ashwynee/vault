package dev.vault;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.*;

@RestController
@RequestMapping("/api")
public class VaultController {
    private final VaultStore store; private final LocalAccessFilter access;
    VaultController(VaultStore store,LocalAccessFilter access){this.store=store;this.access=access;}
    record Password(String password){}
    record Auth(VaultStore.Status status,String session){}
    record Import(VaultStore.Fields fields,String bytes,boolean extract){}
    record Restore(String password,String bytes){}
    @GetMapping("/bootstrap") Map<String,String> bootstrap(){return Map.of("token",access.token());}
    @GetMapping("/status") VaultStore.Status status(@RequestHeader(value="X-Vault-Session",required=false)String session){return store.statusFor(session);}
    @PostMapping("/create") Auth create(@RequestBody Password p)throws Exception{store.create(p.password);return new Auth(store.status(),store.sessionToken());}
    @PostMapping("/unlock") Auth unlock(@RequestBody Password p)throws Exception{store.unlock(p.password);return new Auth(store.status(),store.sessionToken());}
    @PostMapping("/lock") VaultStore.Status lock(){store.lock();return store.status();}
    @GetMapping("/documents") List<VaultStore.Summary> list(@RequestParam(defaultValue="")String q,@RequestParam(defaultValue="")String category){return store.list(q,category);}
    @PostMapping("/documents") VaultStore.Summary add(@RequestBody Import i)throws Exception{
        if(i.bytes==null||i.bytes.length()>11_184_812)throw new IllegalArgumentException("File exceeds 8 MiB.");
        byte[] decoded=Base64.getDecoder().decode(i.bytes);
        try{return store.add(i.fields,decoded,true);}finally{VaultCrypto.wipe(decoded);}
    }
    @GetMapping("/documents/{id}") VaultStore.Detail detail(@PathVariable String id){return store.detail(id);}
    @PutMapping("/documents/{id}") VaultStore.Summary update(@PathVariable String id,@RequestBody VaultStore.Fields fields)throws Exception{return store.update(id,fields);}
    @DeleteMapping("/documents/{id}") void delete(@PathVariable String id)throws Exception{store.delete(id);}
    @GetMapping("/documents/{id}/preview") DocumentExtractor.Preview preview(@PathVariable String id,@RequestParam(defaultValue="1")int page){return store.preview(id,page);}
    @PostMapping("/documents/{id}/extract") VaultStore.Detail extract(@PathVariable String id)throws Exception{return store.reextract(id);}
    @GetMapping("/documents/{id}/download") ResponseEntity<byte[]> download(@PathVariable String id){return attachment(store.download(id),"vault-document."+store.detail(id).document().format().toLowerCase(Locale.ROOT));}
    @GetMapping("/backup") ResponseEntity<byte[]> backup()throws IOException{return attachment(store.backup(),"vault-backup.bin");}
    @PostMapping("/restore") VaultStore.Status restore(@RequestBody Restore r)throws Exception{
        if(r.bytes==null||r.bytes.length()>73_000_000)throw new IllegalArgumentException("Backup too large.");
        store.restore(r.password,Base64.getDecoder().decode(r.bytes));return store.status();
    }
    @GetMapping("/checklists") List<VaultStore.Checklist> checklists(){return store.checklists();}
    private ResponseEntity<byte[]> attachment(byte[] content,String name){return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+name+"\"").body(content);}
    @ExceptionHandler(GeneralSecurityException.class) ResponseEntity<Map<String,String>> badKey(){return error(400,"Wrong passphrase or damaged vault.");}
    @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Map<String,String>> invalid(IllegalArgumentException e){return error(400,e.getMessage()==null?"Invalid input.":e.getMessage());}
    @ExceptionHandler(IllegalStateException.class) ResponseEntity<Map<String,String>> locked(IllegalStateException e){return error(409,e.getMessage());}
    @ExceptionHandler(NoSuchElementException.class) ResponseEntity<Map<String,String>> missing(){return error(404,"Document not found.");}
    @ExceptionHandler(Exception.class) ResponseEntity<Map<String,String>> generic(){return error(500,"Operation failed. No change should be assumed; check vault status.");}
    static ResponseEntity<Map<String,String>> error(int status,String msg){return ResponseEntity.status(status).body(Map.of("error",msg));}
}
