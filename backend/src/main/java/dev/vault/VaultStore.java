package dev.vault;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

@Service
public class VaultStore implements AutoCloseable {
    static final int MAX_FILE=8*1024*1024, MAX_TOTAL=32*1024*1024, MAX_CONTAINER=52*1024*1024, MAX_DOCS=200;
    private static final long IDLE_MS=5*60*1000;
    private static final Set<String> CATEGORIES=Set.of("Education","Identity","Healthcare","Employment","Finance","Purchases","Other");
    record Entry(String id,String title,String category,String type,String format,String expiresOn,String notes,String text,String extraction,String hash,byte[] data,String createdAt,List<String> relatedIds,List<String> tags) {Entry{tags=tags==null?List.of():List.copyOf(tags);}}
    record Snapshot(List<Entry> documents,List<ApplicationRequirements.Saved> applications) {Snapshot(List<Entry> documents){this(documents,List.of());}}
    record Summary(String id,String title,String category,String type,String format,String expiresOn,String notes,String extraction,int size,String createdAt,List<String> relatedIds,List<String> tags) {}
    record Detail(Summary document,String text) {}
    record Status(boolean initialized,boolean unlocked,int count,int limitMiB,long usedBytes,boolean keyFileRequired) {}
    record Fields(String title,String category,String type,String expiresOn,String notes,List<String> relatedIds,List<String> tags) {Fields(String title,String category,String type,String expiresOn,String notes,List<String> relatedIds){this(title,category,type,expiresOn,notes,relatedIds,null);}}
    record Requirement(String type,boolean available) {}
    record Checklist(String name,List<Requirement> requirements) {}
    private final Path file;
    private final ObjectMapper mapper;
    private final FileChannel lockChannel;
    private final FileLock processLock;
    private byte[] key,salt;
    private int containerVersion=VaultCrypto.LEGACY;
    private String sessionToken;
    private int failedAttempts;
    private List<Entry> docs=List.of();
    private List<ApplicationRequirements.Saved> applications=List.of();
    private long lastActivity,nextAttempt;
    @Autowired
    public VaultStore(ObjectMapper mapper,@Value("${vault.home:${user.home}/.vault-local}") String home) throws IOException {
        this(mapper,Path.of(home));
    }
    VaultStore(ObjectMapper mapper,Path home) throws IOException {
        this.mapper=mapper;
        Files.createDirectories(home);
        try {Files.setPosixFilePermissions(home,PosixFilePermissions.fromString("rwx------"));}catch(UnsupportedOperationException ignored){}
        file=home.resolve("vault.bin");
        lockChannel=FileChannel.open(home.resolve("vault.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        FileLock obtained;
        try { obtained=lockChannel.tryLock(); }catch(Exception e){lockChannel.close();throw new IOException("Vault already open",e);}
        if(obtained==null){lockChannel.close();throw new IOException("Vault already open");}
        processLock=obtained;
    }
    synchronized Status status(){expire();return new Status(Files.exists(file),key!=null,key==null?0:docs.size(),32,key==null?0:used(),needsKeyFile());}
    synchronized boolean validSession(String supplied){expire();return key!=null&&sessionToken!=null&&supplied!=null&&MessageDigest.isEqual(sessionToken.getBytes(java.nio.charset.StandardCharsets.US_ASCII),supplied.getBytes(java.nio.charset.StandardCharsets.US_ASCII));}
    synchronized String sessionToken(){return sessionToken;}
    synchronized Status statusFor(String supplied){if(validSession(supplied))return status();return new Status(Files.exists(file),false,0,32,0,needsKeyFile());}
    private boolean needsKeyFile(){
        if(key!=null)return containerVersion==VaultCrypto.KEYFILE;
        if(!Files.exists(file))return true;
        try(var in=Files.newInputStream(file)){return VaultCrypto.version(in.readNBytes(6))==VaultCrypto.KEYFILE;}
        catch(Exception e){throw new IllegalStateException("Vault header cannot be read.");}
    }
    private static byte[] factor(int version,byte[] secret){
        if(version==VaultCrypto.KEYFILE&&(secret==null||secret.length!=VaultCrypto.KEY_BYTES))throw new IllegalArgumentException("Select your 32-byte Vault key file.");
        return version==VaultCrypto.KEYFILE?secret:null;
    }
    private void newSession(){sessionToken=Base64.getUrlEncoder().withoutPadding().encodeToString(VaultCrypto.random(32));lastActivity=System.currentTimeMillis();nextAttempt=0;failedAttempts=0;}
    private void checkAttempt(){if(System.currentTimeMillis()<nextAttempt)throw new IllegalStateException("Wait before trying again.");nextAttempt=System.currentTimeMillis()+Math.min(30_000L,1500L*(++failedAttempts));}
    private long used(){return docs.stream().mapToLong(d->d.data.length).sum();}
    @Scheduled(fixedDelay=15000) synchronized void expire(){if(key!=null&&System.currentTimeMillis()-lastActivity>IDLE_MS)lock();}
    private void requireUnlocked(){expire();if(key==null)throw new IllegalStateException("Unlock Vault first.");lastActivity=System.currentTimeMillis();}
    private static char[] password(String pass,boolean newVault){
        if(pass==null||pass.length()>256||pass.isEmpty()||(newVault&&pass.length()<12))throw new IllegalArgumentException("Use a passphrase of 12–256 characters.");
        return pass.toCharArray();
    }
    synchronized void create(String pass,byte[] keyfile) throws IOException,GeneralSecurityException {
        if(Files.exists(file)||key!=null)throw new IllegalStateException("Vault already exists.");
        factor(VaultCrypto.KEYFILE,keyfile);
        char[] chars=password(pass,true);byte[] candidate=null;byte[] newSalt=VaultCrypto.random(VaultCrypto.SALT_BYTES);
        try {candidate=VaultCrypto.derive(chars,newSalt,keyfile);persist(List.of(),candidate,newSalt,VaultCrypto.KEYFILE);key=candidate;candidate=null;salt=newSalt;containerVersion=VaultCrypto.KEYFILE;docs=List.of();newSession();}
        finally {Arrays.fill(chars,'\0');VaultCrypto.wipe(candidate);}
    }
    synchronized void unlock(String pass,byte[] keyfile) throws IOException,GeneralSecurityException {
        if(!Files.exists(file))throw new IllegalStateException("Create or restore Vault first.");
        expire();checkAttempt();
        char[] chars=password(pass,false);byte[] candidate=null,plain=null;
        try {
            if(key!=null){
                candidate=VaultCrypto.derive(chars,salt,factor(containerVersion,keyfile));
                if(!MessageDigest.isEqual(candidate,key))throw new GeneralSecurityException("Invalid credentials");
                newSession();return;
            }
            byte[] data=readContainer();int version=VaultCrypto.version(data);byte[] newSalt=VaultCrypto.salt(data);
            candidate=VaultCrypto.derive(chars,newSalt,factor(version,keyfile));
            plain=VaultCrypto.decrypt(data,candidate);Snapshot parsed=parse(plain);
            docs=parsed.documents;applications=parsed.applications;key=candidate;candidate=null;salt=newSalt;containerVersion=version;newSession();
        }finally{Arrays.fill(chars,'\0');VaultCrypto.wipe(candidate);VaultCrypto.wipe(plain);}
    }
    synchronized void enableKeyFile(String pass,byte[] keyfile)throws IOException,GeneralSecurityException{
        requireUnlocked();if(containerVersion!=VaultCrypto.LEGACY)throw new IllegalStateException("Vault already requires a key file.");
        checkAttempt();factor(VaultCrypto.KEYFILE,keyfile);
        char[] chars=password(pass,false);byte[] oldCandidate=null,newCandidate=null,newSalt=VaultCrypto.random(VaultCrypto.SALT_BYTES);
        try {
            oldCandidate=VaultCrypto.derive(chars,salt);
            if(!MessageDigest.isEqual(oldCandidate,key))throw new GeneralSecurityException("Invalid credentials");
            newCandidate=VaultCrypto.derive(chars,newSalt,keyfile);
            persist(docs,newCandidate,newSalt,VaultCrypto.KEYFILE);
            VaultCrypto.wipe(key);key=newCandidate;newCandidate=null;salt=newSalt;containerVersion=VaultCrypto.KEYFILE;newSession();
        }finally{Arrays.fill(chars,'\0');VaultCrypto.wipe(oldCandidate);VaultCrypto.wipe(newCandidate);}
    }
    private Snapshot parse(byte[] plain) throws IOException {
        Snapshot snapshot=mapper.readValue(plain,Snapshot.class);List<Entry> items=snapshot.documents();
        if(items==null||items.size()>MAX_DOCS||items.stream().anyMatch(d->d==null||d.data==null||d.data.length>MAX_FILE)||items.stream().mapToLong(d->d.data.length).sum()>MAX_TOTAL)throw new IOException("Invalid vault payload");
        try {
            Set<String> ids=new HashSet<>();
            for(Entry e:items){
                if(!ids.add(UUID.fromString(e.id).toString())||!CATEGORIES.contains(e.category)||!validType(e.type)||!Set.of("PDF","PNG","JPG","TXT").contains(e.format)||e.title==null||e.title.length()>180||e.notes==null||e.notes.length()>2000||e.text==null||e.text.length()>DocumentExtractor.TEXT_LIMIT||e.hash==null||!e.hash.matches("[0-9a-f]{64}")||e.extraction==null||e.createdAt==null||e.relatedIds==null||e.relatedIds.size()>30||e.expiresOn==null||!validTags(e.tags))throw new IllegalArgumentException();
                if(!e.expiresOn.isEmpty())LocalDate.parse(e.expiresOn);
            }
            for(Entry e:items)if(e.relatedIds.stream().anyMatch(x->x==null||x.equals(e.id)||!ids.contains(x)))throw new IllegalArgumentException();
        }catch(RuntimeException e){throw new IOException("Invalid vault payload");}
        try {
            var apps=snapshot.applications==null?List.<ApplicationRequirements.Saved>of():snapshot.applications;
            if(apps.size()>30||apps.stream().map(ApplicationRequirements.Saved::id).distinct().count()!=apps.size())throw new IllegalArgumentException();
            List<ApplicationRequirements.Saved> safe=new ArrayList<>();
            for(var a:apps){UUID.fromString(a.id());safe.add(normalizeApplication(a.id(),new ApplicationRequirements.Draft(a.name(),a.url(),a.items())));}
            return new Snapshot(List.copyOf(items),List.copyOf(safe));
        }catch(RuntimeException e){throw new IOException("Invalid checklist data");}
    }
    synchronized void lock(){VaultCrypto.wipe(key);key=null;salt=null;sessionToken=null;for(Entry e:docs)VaultCrypto.wipe(e.data);docs=List.of();applications=List.of();}
    private byte[] readContainer() throws IOException {long length=Files.size(file);if(length>MAX_CONTAINER||length<32)throw new IOException("Invalid container size");try(var in=Files.newInputStream(file)){byte[] data=in.readNBytes(MAX_CONTAINER+1);if(data.length>MAX_CONTAINER)throw new IOException("Invalid container size");return data;}}
    private void persist(List<Entry> entries,byte[] encryptionKey,byte[] encryptionSalt) throws IOException,GeneralSecurityException {persist(entries,encryptionKey,encryptionSalt,containerVersion);}
    private void persist(List<Entry> entries,byte[] encryptionKey,byte[] encryptionSalt,int version) throws IOException,GeneralSecurityException {
        persist(entries,applications,encryptionKey,encryptionSalt,version);
    }
    private void persist(List<Entry> entries,List<ApplicationRequirements.Saved> apps,byte[] encryptionKey,byte[] encryptionSalt,int version)throws IOException,GeneralSecurityException{
        byte[] plain=mapper.writeValueAsBytes(new Snapshot(entries,apps));
        try {byte[] encrypted=VaultCrypto.encrypt(plain,encryptionKey,encryptionSalt,version);if(encrypted.length>MAX_CONTAINER)throw new IllegalArgumentException("Vault capacity reached.");writeAtomic(encrypted);}
        finally{VaultCrypto.wipe(plain);}
    }
    private void writeAtomic(byte[] encrypted) throws IOException {
        Path tmp=Files.createTempFile(file.getParent(),".encrypted-",".tmp");
        try {
            try {Files.setPosixFilePermissions(tmp,PosixFilePermissions.fromString("rw-------"));}catch(UnsupportedOperationException ignored){}
            try(var channel=FileChannel.open(tmp,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING)){var buffer=java.nio.ByteBuffer.wrap(encrypted);while(buffer.hasRemaining())channel.write(buffer);channel.force(true);}
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    private static String field(String value,int limit){String v=value==null?"":value.strip();if(v.length()>limit||v.chars().anyMatch(c->Character.isISOControl(c)&&c!=10&&c!=13&&c!=9))throw new IllegalArgumentException("Invalid document field.");return v;}
    private static boolean validType(String type){return type!=null&&!type.isBlank()&&type.length()<=50&&type.equals(type.strip())&&type.chars().noneMatch(Character::isISOControl);}
    private static boolean validTags(List<String> tags){return tags!=null&&tags.size()<=12&&tags.stream().allMatch(t->t!=null&&!t.isBlank()&&t.length()<=32&&t.equals(t.strip())&&t.chars().noneMatch(Character::isISOControl))&&tags.stream().map(t->t.toLowerCase(Locale.ROOT)).distinct().count()==tags.size();}
    private static List<String> tags(List<String> tags){
        if(tags==null)return List.of();
        if(tags.size()>12)throw new IllegalArgumentException("Use up to 12 tags, each up to 32 characters.");
        LinkedHashMap<String,String> unique=new LinkedHashMap<>();
        for(String tag:tags){String t=field(tag,32);if(t.isBlank())continue;if(t.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid tag.");unique.putIfAbsent(t.toLowerCase(Locale.ROOT),t);}
        return List.copyOf(unique.values());
    }
    private Fields normalize(Fields f,String inferred,String id){
        if(f==null)throw new IllegalArgumentException("Document fields required.");
        String title=field(f.title,180);if(title.isEmpty())throw new IllegalArgumentException("Title required.");
        String category=field(f.category,50);String type=field(f.type,50);
        if(type.isEmpty())type=inferred;
        if(category.isEmpty())category=category(type);
        if(!CATEGORIES.contains(category)||!validType(type))throw new IllegalArgumentException("Invalid category or document type.");
        String expires=field(f.expiresOn,10);
        if(!expires.isEmpty())try{LocalDate.parse(expires);}catch(Exception e){throw new IllegalArgumentException("Invalid expiry date.");}
        List<String> links=f.relatedIds==null?List.of():f.relatedIds.stream().distinct().toList();
        if(links.size()>30||links.stream().anyMatch(x->x==null||x.equals(id)||docs.stream().noneMatch(d->d.id.equals(x))))throw new IllegalArgumentException("Invalid document relationship.");
        return new Fields(title,category,type,expires,field(f.notes,2000),links,tags(f.tags));
    }
    private static String infer(String text) {
        String t=text.toLowerCase(Locale.ROOT);
        for(String type:List.of("Internship certificate","Degree certificate","Insurance policy","Medical bill","Claim form","Passport","Transcript","Resume","Identity proof","Receipt"))if(t.contains(type.toLowerCase(Locale.ROOT)))return type;
        return "Other";
    }
    private static String category(String t){return switch(t){case "Transcript","Degree certificate"->"Education";case "Resume","Internship certificate"->"Employment";case "Passport","Identity proof"->"Identity";case "Insurance policy","Claim form","Medical bill"->"Healthcare";case "Receipt"->"Purchases";default->"Other";};}
    private static Summary summary(Entry e){return new Summary(e.id,e.title,e.category,e.type,e.format,e.expiresOn,e.notes,e.extraction,e.data.length,e.createdAt,e.relatedIds,e.tags);}
    synchronized List<Summary> list(String query,String category){requireUnlocked();String q=field(query,200).toLowerCase(Locale.ROOT);String cat=field(category,50);return docs.stream().filter(d->cat.isEmpty()||cat.equals(d.category)).filter(d->(d.title+" "+d.type+" "+String.join(" ",d.tags)+" "+d.notes+" "+d.text).toLowerCase(Locale.ROOT).contains(q)).map(VaultStore::summary).toList();}
    private Entry find(String id){return docs.stream().filter(d->d.id.equals(id)).findFirst().orElseThrow(()->new NoSuchElementException("Document not found."));}
    synchronized Detail detail(String id){requireUnlocked();Entry e=find(id);return new Detail(summary(e),e.text);}
    synchronized byte[] download(String id){requireUnlocked();return find(id).data.clone();}
    synchronized Summary add(Fields fields,byte[] data,boolean extract) throws Exception {
        requireUnlocked();if(data==null||data.length==0||data.length>MAX_FILE||docs.size()>=MAX_DOCS||used()+data.length>MAX_TOTAL)throw new IllegalArgumentException("File or vault capacity exceeded.");
        if(fields==null)throw new IllegalArgumentException("Document fields required.");
        String format=DocumentExtractor.format(data);
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        if(docs.stream().anyMatch(d->d.hash.equals(hash)))throw new IllegalArgumentException("An identical document already exists.");
        String id=UUID.randomUUID().toString();
        var extraction=DocumentExtractor.extract(data,format);
        var f=normalize(fields,infer(fields.title+" "+extraction.text()),id);
        Entry e=new Entry(id,f.title,f.category,f.type,format,f.expiresOn,f.notes,extraction.text(),extraction.state(),hash,data.clone(),Instant.now().toString(),f.relatedIds,f.tags);
        var updated=new ArrayList<>(docs);updated.add(e);
        try{persist(updated,key,salt);docs=List.copyOf(updated);return summary(e);}catch(Exception ex){VaultCrypto.wipe(e.data);throw ex;}
    }
    synchronized DocumentExtractor.Preview preview(String id,int page){requireUnlocked();Entry e=find(id);return DocumentExtractor.preview(e.data,e.format,page);}
    synchronized Detail reextract(String id)throws Exception{
        requireUnlocked();Entry old=find(id);var ex=DocumentExtractor.extract(old.data,old.format);
        Entry e=new Entry(old.id,old.title,old.category,old.type,old.format,old.expiresOn,old.notes,ex.text(),ex.state(),old.hash,old.data,old.createdAt,old.relatedIds,old.tags);
        List<Entry> updated=docs.stream().map(d->d.id.equals(id)?e:d).toList();persist(updated,key,salt);docs=updated;return new Detail(summary(e),e.text);
    }
    synchronized Summary update(String id,Fields fields) throws Exception {
        requireUnlocked();Entry old=find(id);var f=normalize(fields,old.type,id);
        Entry e=new Entry(id,f.title,f.category,f.type,old.format,f.expiresOn,f.notes,old.text,old.extraction,old.hash,old.data,old.createdAt,f.relatedIds,fields.tags==null?old.tags:f.tags);
        List<Entry> updated=docs.stream().map(d->d.id.equals(id)?e:d).toList();persist(updated,key,salt);docs=updated;return summary(e);
    }
    synchronized void delete(String id) throws Exception {
        requireUnlocked();Entry removed=find(id);
        List<Entry> updated=docs.stream().filter(d->!d.id.equals(id)).map(d->new Entry(d.id,d.title,d.category,d.type,d.format,d.expiresOn,d.notes,d.text,d.extraction,d.hash,d.data,d.createdAt,d.relatedIds.stream().filter(x->!x.equals(id)).toList(),d.tags)).toList();
        persist(updated,key,salt);docs=updated;VaultCrypto.wipe(removed.data);
    }
    synchronized byte[] backup() throws IOException {requireUnlocked();return readContainer();}
    synchronized void restore(String pass,byte[] encrypted,byte[] keyfile) throws Exception {
        if(Files.exists(file)||key!=null)throw new IllegalStateException("Restore is available only into an empty Vault.");
        if(encrypted==null||encrypted.length>MAX_CONTAINER)throw new IllegalArgumentException("Invalid backup.");
        checkAttempt();
        char[] chars=password(pass,false);byte[] candidate=null,plain=null;
        List<Entry> items=null;
        try{byte[] newSalt=VaultCrypto.salt(encrypted);candidate=VaultCrypto.derive(chars,newSalt,factor(VaultCrypto.version(encrypted),keyfile));plain=VaultCrypto.decrypt(encrypted,candidate);items=parse(plain).documents;writeAtomic(encrypted);nextAttempt=0;failedAttempts=0;}
        finally{Arrays.fill(chars,'\0');VaultCrypto.wipe(candidate);VaultCrypto.wipe(plain);if(items!=null)items.forEach(d->VaultCrypto.wipe(d.data));}
    }
    synchronized byte[] convert(String id,DocumentConverter.Options options){
        requireUnlocked();if(options==null)throw new IllegalArgumentException("Conversion settings required.");
        return DocumentExtractor.convert(find(id).data,options);
    }
    private static ApplicationRequirements.Saved normalizeApplication(String id,ApplicationRequirements.Draft draft){
        if(draft==null||draft.items()==null||draft.items().isEmpty()||draft.items().size()>30)throw new IllegalArgumentException("Enter 1–30 document requirements.");
        String name=field(draft.name(),120),url=field(draft.url(),2048);
        if(name.isBlank())throw new IllegalArgumentException("Application name required.");
        if(!url.isBlank())ApplicationRequirements.publicUri(url);
        var items=new ArrayList<ApplicationRequirements.Item>();
        for(var i:draft.items()){
            String label=field(i.name(),100),format=field(i.format(),4).toUpperCase(Locale.ROOT),evidence=field(i.evidence(),500);
            if(label.isEmpty()||!Set.of("","PDF","PNG","JPG","TXT").contains(format)||i.minKb()<0||i.maxKb()<0||i.minKb()>8192||i.maxKb()>8192||
                i.maxKb()!=0&&i.minKb()>i.maxKb()||i.width()<0||i.height()<0||i.width()>1600||i.height()>1600||(i.width()==0)!=(i.height()==0)||
                (format.equals("PDF")||format.equals("TXT"))&&i.width()!=0)throw new IllegalArgumentException("Invalid requirement size, format or dimensions.");
            items.add(new ApplicationRequirements.Item(label,format,i.minKb(),i.maxKb(),i.width(),i.height(),evidence));
        }
        return new ApplicationRequirements.Saved(id,name,url,List.copyOf(items));
    }
    synchronized List<ApplicationRequirements.View> applications(){
        requireUnlocked();return applications.stream().map(a->new ApplicationRequirements.View(a.id(),a.name(),a.url(),
            a.items().stream().map(i->new ApplicationRequirements.Match(i,docs.stream().filter(d->d.expiresOn.isEmpty()||!LocalDate.parse(d.expiresOn).isBefore(LocalDate.now())).map(VaultStore::summary).filter(d->ApplicationRequirements.matches(i,d)).toList())).toList())).toList();
    }
    synchronized ApplicationRequirements.Saved saveApplication(String id,ApplicationRequirements.Draft draft)throws Exception{
        requireUnlocked();var updated=new ArrayList<>(applications);
        if(id==null){if(updated.size()>=30)throw new IllegalArgumentException("Maximum 30 saved applications.");id=UUID.randomUUID().toString();}
        else{String editId=id;if(!updated.removeIf(a->a.id().equals(editId)))throw new NoSuchElementException();}
        var a=normalizeApplication(id,draft);updated.add(a);persist(docs,updated,key,salt,containerVersion);applications=List.copyOf(updated);return a;
    }
    synchronized void deleteApplication(String id)throws Exception{
        requireUnlocked();var updated=new ArrayList<>(applications);if(!updated.removeIf(a->a.id().equals(id)))throw new NoSuchElementException();
        persist(docs,updated,key,salt,containerVersion);applications=List.copyOf(updated);
    }
    synchronized List<Checklist> checklists(){
        requireUnlocked();
        Map<String,List<String>> templates=new LinkedHashMap<>();
        templates.put("Graduate application",List.of("Resume","Transcript","Degree certificate","Internship certificate"));
        templates.put("Study abroad",List.of("Passport","Transcript","Degree certificate"));
        templates.put("Insurance claim",List.of("Insurance policy","Claim form","Medical bill"));
        return templates.entrySet().stream().map(t->new Checklist(t.getKey(),t.getValue().stream().map(type->new Requirement(type,docs.stream().anyMatch(d->d.type.equals(type)&&(d.expiresOn.isEmpty()||!LocalDate.parse(d.expiresOn).isBefore(LocalDate.now()))))).toList())).toList();
    }
    @PreDestroy public synchronized void close() throws IOException {lock();processLock.release();lockChannel.close();}
}
