package dev.vault;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

/** Mandatory extraction and safe-format raster previews. Child parsers are bounded but not OS-sandboxed. */
final class DocumentExtractor {
    static final int TEXT_LIMIT=32_768, PREVIEW_LIMIT=8*1024*1024;
    record Extraction(String text,String state) {}
    record Preview(int page,int pages,String mime,String text,byte[] image) {}
    private record Result(byte[] bytes,String error){}
    static String format(byte[] b) {
        if(b.length>=5 && new String(b,0,5,StandardCharsets.US_ASCII).equals("%PDF-")) return "PDF";
        if(b.length>=8 && Arrays.equals(Arrays.copyOf(b,8),new byte[]{(byte)137,80,78,71,13,10,26,10})) return "PNG";
        if(b.length>=3 && b[0]==(byte)255 && b[1]==(byte)216 && b[2]==(byte)255) return "JPG";
        try {
            var decoded=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b));
            if(decoded.chars().allMatch(c->c==9||c==10||c==13||!Character.isISOControl(c))) return "TXT";
        } catch(java.nio.charset.CharacterCodingException ignored) {}
        throw new IllegalArgumentException("Supported files: PDF, PNG, JPG and UTF-8 text.");
    }
    static String[] worker(String mode,int page,String... extra){
        String cp=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
        String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows")?"java.exe":"java").toString();
        List<String> args=new ArrayList<>(List.of(java,"-Xmx192m","-Djava.awt.headless=true"));
        if(!cp.contains(File.pathSeparator)&&cp.endsWith(".jar")){
            args.add("-Dloader.main=dev.vault.DocumentWorker");args.addAll(List.of("-cp",cp,"org.springframework.boot.loader.launch.PropertiesLauncher"));
        }else args.addAll(List.of("-cp",cp,"dev.vault.DocumentWorker"));
        args.add(mode);args.add(Integer.toString(page));args.addAll(List.of(extra));return args.toArray(String[]::new);
    }
    private static Result run(byte[] data,int limit,int seconds,String... args){
        Process process=null;ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor();
        try{
            var builder=new ProcessBuilder(args).redirectError(Boolean.getBoolean("vault.test.worker-logs")?ProcessBuilder.Redirect.INHERIT:ProcessBuilder.Redirect.DISCARD);
            if(Boolean.getBoolean("vault.packaged")&&Path.of(args[0]).getFileName().toString().equalsIgnoreCase("tesseract.exe")){
                Path bin=Path.of(args[0]).getParent();builder.directory(bin.toFile());
                builder.environment().put("PATH",bin+File.pathSeparator+Path.of(System.getenv("SystemRoot"),"System32"));
                builder.environment().remove("TESSDATA_PREFIX");
            }
            process=builder.start();
            final Process p=process;
            Future<?> input=pool.submit(()->{try(var out=p.getOutputStream()){out.write(data);}catch(IOException ignored){}});
            Future<byte[]> output=pool.submit(()->{try(var in=p.getInputStream()){byte[] bytes=in.readNBytes(limit+1);if(bytes.length>limit)p.destroyForcibly();return bytes;}});
            if(!p.waitFor(seconds,TimeUnit.SECONDS)){p.destroyForcibly();return new Result(null,"timeout");}
            input.get(1,TimeUnit.SECONDS);byte[] out=output.get(1,TimeUnit.SECONDS);
            if(p.exitValue()!=0||out.length>limit)return new Result(null,"invalid");
            return new Result(out,null);
        }catch(InterruptedException ex){Thread.currentThread().interrupt();return new Result(null,"timeout");}
        catch(IOException ex){return new Result(null,"unavailable");}
        catch(Exception ex){return new Result(null,"invalid");}
        finally{if(process!=null&&process.isAlive())process.destroyForcibly();pool.shutdownNow();}
    }
    private static Extraction capped(String t,boolean truncated,String name){
        String value=t.strip();if(value.isEmpty())throw new IllegalArgumentException("No readable text detected. Use a clearer scan or a text document.");
        return new Extraction(value.substring(0,Math.min(value.length(),TEXT_LIMIT)),truncated||value.length()>TEXT_LIMIT?name+" (partial)":name);
    }
    static Preview preview(byte[] data,String format,int page){
        if(page<1||page>500)throw new IllegalArgumentException("Invalid preview page.");
        if(format.equals("TXT")){
            if(page!=1)throw new IllegalArgumentException("Invalid preview page.");
            String t=new String(data,StandardCharsets.UTF_8);
            return new Preview(1,1,"text/plain",t.substring(0,Math.min(100_000,t.length())),null);
        }
        if(!format.equals("PDF")&&page!=1)throw new IllegalArgumentException("Invalid preview page.");
        Result r=run(data,PREVIEW_LIMIT+4,60,worker(format.equals("PDF")?"pdf":"image",page));
        if(r.error!=null||r.bytes.length<12)throw new IllegalArgumentException("Preview could not be rendered safely. The file may be damaged or exceed preview limits.");
        try(var input=new DataInputStream(new ByteArrayInputStream(r.bytes))){
            int pages=input.readInt();byte[] png=input.readAllBytes();
            if(pages<page||pages>500||!format(png).equals("PNG"))throw new IOException();
            return new Preview(page,pages,"image/png",null,png);
        }catch(Exception e){throw new IllegalArgumentException("Preview could not be rendered safely.");}
        finally{VaultCrypto.wipe(r.bytes);}
    }
    static String[] ocrCommand(){
        if(!Boolean.getBoolean("vault.packaged"))return new String[]{"tesseract","stdin","stdout","-l","eng"};
        // jpackage app image: the boot JAR and the private OCR directory are siblings.
        // No PATH fallback in installed mode: never run an unrelated executable.
        String cp=System.getProperty("java.class.path");
        if(cp==null||cp.contains(File.pathSeparator)||!cp.endsWith(".jar"))throw new IllegalStateException("Packaged Vault classpath is invalid.");
        Path root=Path.of(cp).toAbsolutePath().normalize().getParent().resolve("ocr");
        Path binary=root.resolve(System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows")?"tesseract.exe":"tesseract");
        Path data=root.resolve("tessdata");
        if(!Files.isRegularFile(binary)||!Files.isRegularFile(data.resolve("eng.traineddata")))throw new IllegalStateException("Bundled OCR files are missing. Reinstall Vault.");
        return new String[]{binary.toString(),"stdin","stdout","--tessdata-dir",data.toString(),"-l","eng"};
    }
    private static String ocr(byte[] png){
        Result r=run(png,TEXT_LIMIT*4+16,45,ocrCommand());
        if("unavailable".equals(r.error))throw new IllegalArgumentException("OCR is required. Install Tesseract with English language data and add it to PATH.");
        if(r.error!=null)throw new IllegalArgumentException("Text extraction failed or exceeded its time limit. Try a smaller, clearer document.");
        try{return new String(r.bytes,StandardCharsets.UTF_8);}finally{VaultCrypto.wipe(r.bytes);}
    }
    static Extraction extract(byte[] data,String format) {
        if(format.equals("TXT"))return capped(new String(data,StandardCharsets.UTF_8),false,"extracted");
        if(!format.equals("PDF")){
            var p=preview(data,format,1);
            try{return capped(ocr(p.image),false,"OCR extracted");}finally{VaultCrypto.wipe(p.image);}
        }
        Result r=run(data,TEXT_LIMIT*4+5,60,worker("text",1));
        if(r.error!=null||r.bytes.length<5)throw new IllegalArgumentException("PDF extraction failed. Use an unencrypted PDF with valid pages, within the limits.");
        int pages;boolean partial;String text;
        try(var in=new DataInputStream(new ByteArrayInputStream(r.bytes))){
            partial=in.readBoolean();pages=in.readInt();if(pages<1||pages>500)throw new IOException();text=new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }catch(IOException ex){throw new IllegalArgumentException("PDF extraction failed.");}
        finally{VaultCrypto.wipe(r.bytes);}
        if(!text.isBlank())return capped(text,partial,"extracted");
        StringBuilder result=new StringBuilder();
        for(int page=1;page<=Math.min(3,pages)&&result.length()<TEXT_LIMIT;page++){
            var p=preview(data,format,page);
            try{String recognized=ocr(p.image);if(!recognized.isBlank())result.append(recognized).append('\n');}finally{VaultCrypto.wipe(p.image);}
        }
        return capped(result.toString(),pages>3,"OCR extracted");
    }
    static byte[] convert(byte[] data,DocumentConverter.Options o){
        Result r=run(data,o.maxBytes(),90,worker("convert",1,o.format(),""+o.width(),""+o.height(),""+o.minBytes(),""+o.maxBytes(),""+o.page()));
        if(r.error!=null||r.bytes.length<o.minBytes()||r.bytes.length>o.maxBytes()||!format(r.bytes).equals(o.format()))
            throw new IllegalArgumentException("Cannot meet the requested size or format safely. Try a wider size range, smaller dimensions, JPG, or a shorter PDF.");
        return r.bytes;
    }
    static String fetchPage(String url){
        var r=run(url.getBytes(StandardCharsets.UTF_8),100_000,15,worker("website",1));
        if(r.error!=null)throw new IllegalArgumentException("Website could not be read. Use a public HTTPS page or paste the requirements text instead.");
        return new String(r.bytes,StandardCharsets.UTF_8);
    }
    private DocumentExtractor(){}
}
