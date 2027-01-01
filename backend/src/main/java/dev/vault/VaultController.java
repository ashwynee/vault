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
    record Password(String password,String keyFile){}
    record Auth(VaultStore.Status status,String session){}
    record Import(VaultStore.Fields fields,String bytes,boolean extract){}
    record Restore(String password,String bytes,String keyFile){}
    static byte[] keyFile(String encoded){if(encoded==null||encoded.isBlank())return null;if(encoded.length()!=44)throw new IllegalArgumentException("Invalid Vault key file.");byte[] key=Base64.getDecoder().decode(encoded);if(key.length!=32){VaultCrypto.wipe(key);throw new IllegalArgumentException("Invalid Vault key file.");}return key;}
    @GetMapping("/bootstrap") Map<String,String> bootstrap(){return Map.of("token",access.token(),"version","0.5.0");}
    @GetMapping("/status") VaultStore.Status status(@RequestHeader(value="X-Vault-Session",required=false)String session){return store.statusFor(session);}
    @PostMapping("/create") Auth create(@RequestBody Password p)throws Exception{byte[] key=keyFile(p.keyFile);try{store.create(p.password,key);return new Auth(store.status(),store.sessionToken());}finally{VaultCrypto.wipe(key);}}
    @PostMapping("/unlock") Auth unlock(@RequestBody Password p)throws Exception{byte[] key=keyFile(p.keyFile);try{store.unlock(p.password,key);return new Auth(store.status(),store.sessionToken());}finally{VaultCrypto.wipe(key);}}
    @PostMapping("/enable-key-file") Auth enableKeyFile(@RequestBody Password p)throws Exception{byte[] key=keyFile(p.keyFile);try{store.enableKeyFile(p.password,key);return new Auth(store.status(),store.sessionToken());}finally{VaultCrypto.wipe(key);}}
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
        byte[] key=keyFile(r.keyFile);try{store.restore(r.password,Base64.getDecoder().decode(r.bytes),key);return store.status();}finally{VaultCrypto.wipe(key);}
    }
    @PostMapping("/documents/{id}/convert") ResponseEntity<byte[]> convert(@PathVariable String id,@RequestBody DocumentConverter.Options options){
        return attachment(store.convert(id,options),"vault-converted."+options.format().toLowerCase(Locale.ROOT));
    }
    record TemporaryConversion(String bytes,DocumentConverter.Options options){}
    @PostMapping("/convert-file") ResponseEntity<byte[]> convertFile(@RequestBody TemporaryConversion input){
        if(input.bytes()==null||input.bytes().length()>11_184_812||input.options()==null)throw new IllegalArgumentException("Choose a file up to 8 MiB and conversion settings.");
        byte[] data=Base64.getDecoder().decode(input.bytes());
        try{if(data.length<1||data.length>VaultStore.MAX_FILE)throw new IllegalArgumentException("File exceeds size limit.");
            return attachment(DocumentExtractor.convert(data,input.options()),"vault-converted."+input.options().format().toLowerCase(Locale.ROOT));
        }finally{VaultCrypto.wipe(data);}
    }
    record Analyze(String url,String text){}
    @PostMapping("/applications/analyze") List<ApplicationRequirements.Item> analyze(@RequestBody Analyze input){
        if(input.text()!=null&&!input.text().isBlank())return ApplicationRequirements.suggest(input.text());
        String url=input.url();if(url==null)throw new IllegalArgumentException("Paste a public HTTPS link or requirements text.");
        ApplicationRequirements.publicUri(url);return ApplicationRequirements.suggest(DocumentExtractor.fetchPage(url));
    }
    @GetMapping("/applications") List<ApplicationRequirements.View> applications(){return store.applications();}
    @PostMapping("/applications") ApplicationRequirements.Saved saveApplication(@RequestBody ApplicationRequirements.Draft draft)throws Exception{return store.saveApplication(null,draft);}
    @PutMapping("/applications/{id}") ApplicationRequirements.Saved updateApplication(@PathVariable String id,@RequestBody ApplicationRequirements.Draft draft)throws Exception{return store.saveApplication(id,draft);}
    @DeleteMapping("/applications/{id}") void deleteApplication(@PathVariable String id)throws Exception{store.deleteApplication(id);}
    @GetMapping("/checklists") List<VaultStore.Checklist> checklists(){return store.checklists();}
    private ResponseEntity<byte[]> attachment(byte[] content,String name){return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+name+"\"").body(content);}
    @ExceptionHandler(GeneralSecurityException.class) ResponseEntity<Map<String,String>> badKey(){return error(400,"Wrong passphrase, incorrect key file or damaged vault.");}
    @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Map<String,String>> invalid(IllegalArgumentException e){return error(400,e.getMessage()==null?"Invalid input.":e.getMessage());}
    @ExceptionHandler(IllegalStateException.class) ResponseEntity<Map<String,String>> locked(IllegalStateException e){return error(409,e.getMessage());}
    @ExceptionHandler(NoSuchElementException.class) ResponseEntity<Map<String,String>> missing(){return error(404,"Document not found.");}
    @ExceptionHandler(Exception.class) ResponseEntity<Map<String,String>> generic(){return error(500,"Operation failed. No change should be assumed; check vault status.");}
    static ResponseEntity<Map<String,String>> error(int status,String msg){return ResponseEntity.status(status).body(Map.of("error",msg));}
}
