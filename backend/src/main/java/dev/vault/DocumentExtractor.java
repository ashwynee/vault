package dev.vault;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;

/** Optional local, bounded extraction. Never invokes a shell or writes plaintext temp files. */
final class DocumentExtractor {
    static final int TEXT_LIMIT=32_768;
    record Extraction(String text,String state) {}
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
    static Extraction extract(byte[] data,String format) {
        if(format.equals("TXT")) {
            String t=new String(data,StandardCharsets.UTF_8);
            return new Extraction(t.substring(0,Math.min(t.length(),TEXT_LIMIT)),t.length()>TEXT_LIMIT?"truncated":"extracted");
        }
        String[] args=format.equals("PDF")?new String[]{"pdftotext","-f","1","-l","20","-","-"}:new String[]{"tesseract","stdin","stdout","-l","eng"};
        Process process=null;
        ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor();
        try {
            process=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            final Process p=process;
            Future<?> input=pool.submit(()->{try(var out=p.getOutputStream()){out.write(data);}catch(IOException ignored){}});
            Future<byte[]> output=pool.submit(()->{try(var in=p.getInputStream()){return in.readNBytes(TEXT_LIMIT+1);}});
            if(!p.waitFor(12,TimeUnit.SECONDS)) {p.destroyForcibly();return new Extraction("","timeout");}
            input.get(1,TimeUnit.SECONDS);
            byte[] text=output.get(1,TimeUnit.SECONDS);
            if(p.exitValue()!=0)return new Extraction("","unavailable");
            return new Extraction(new String(text,0,Math.min(text.length,TEXT_LIMIT),StandardCharsets.UTF_8),text.length>TEXT_LIMIT?"truncated":text.length==0?"empty":"extracted");
        } catch(InterruptedException ex){Thread.currentThread().interrupt();return new Extraction("","unavailable");}
        catch(Exception ex){return new Extraction("","unavailable");}
        finally {if(process!=null&&process.isAlive())process.destroyForcibly();pool.shutdownNow();}
    }
    private DocumentExtractor(){}
}
