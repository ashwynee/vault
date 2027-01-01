package dev.vault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.awt.Color;
import java.io.*;
import java.net.InetAddress;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import static org.junit.jupiter.api.Assertions.*;

class ApplicationToolsTest {
    @TempDir Path home;
    @Test void recognizesRequirementsAndPreservesSource()throws Exception{
        String text=ApplicationRequirements.htmlText("<html><body><h2>Fictional application</h2><ul><li>Passport-size photograph JPG 20–50 KB 200 x 230 pixels</li><li>Resume PDF max 2 MB</li><li>Signature PNG 5 KB to 25 KB</li></ul></body></html>");
        var items=ApplicationRequirements.suggest(text);
        assertEquals(3,items.size(),items.toString());
        var photo=items.stream().filter(i->i.name().equals("Photograph")).findFirst().orElseThrow();
        assertEquals("JPG",photo.format());assertEquals(20,photo.minKb());assertEquals(50,photo.maxKb());assertEquals(200,photo.width());assertEquals(230,photo.height());assertTrue(photo.evidence().contains("photograph"));
        var resume=items.stream().filter(i->i.name().equals("Resume")).findFirst().orElseThrow();assertEquals(2000,resume.maxKb());
        assertTrue(ApplicationRequirements.suggest("Resume and photograph PDF max 500 KB").stream().allMatch(i->i.maxKb()==0));
    }
    @Test void blocksLocalAndNonPublicTargets()throws Exception{
        for(String url:List.of("http://example.com/","https://user:pass@example.com/","https://example.com:444/","file:///etc/passwd","https://localhost/","https://[::1]/"))
            assertThrows(IllegalArgumentException.class,()->ApplicationRequirements.publicUri(url));
        for(String ip:List.of("127.0.0.1","10.1.2.3","172.16.1.2","192.168.1.2","169.254.169.254","100.64.0.1","192.0.2.1","198.51.100.1","203.0.113.1","::1","224.0.0.1"))
            assertFalse(ApplicationRequirements.publicAddress(InetAddress.getByName(ip)),ip);
        assertTrue(ApplicationRequirements.publicAddress(InetAddress.getByName("8.8.8.8")));
    }
    @Test void conversionProducesExactDimensionsAndSizeOrFails()throws Exception{
        var img=new BufferedImage(320,240,BufferedImage.TYPE_INT_RGB);var g=img.createGraphics();g.setColor(Color.WHITE);g.fillRect(0,0,320,240);g.setColor(Color.BLACK);g.drawString("FICTIONAL",40,50);g.dispose();
        var out=new ByteArrayOutputStream();ImageIO.write(img,"PNG",out);byte[] input=out.toByteArray();
        var jpg=DocumentExtractor.convert(input,new DocumentConverter.Options("JPG",200,230,100,50_000,1));
        assertEquals("JPG",DocumentExtractor.format(jpg));assertTrue(jpg.length<=50_000);
        var decoded=ImageIO.read(new ByteArrayInputStream(jpg));assertEquals(200,decoded.getWidth());assertEquals(230,decoded.getHeight());
        var pdf=DocumentExtractor.convert(input,new DocumentConverter.Options("PDF",0,0,0,100_000,1));try(var p=Loader.loadPDF(pdf)){assertEquals(1,p.getNumberOfPages());}
        assertThrows(IllegalArgumentException.class,()->DocumentExtractor.convert(input,new DocumentConverter.Options("JPG",200,230,0,10,1)));
    }
    @Test void savedChecklistEncryptedAndSurvivesLockAndRestore()throws Exception{
        var mapper=new ObjectMapper();byte[] factor=new byte[32];String pass="synthetic test passphrase";byte[] backup;
        try(var vault=new VaultStore(mapper,home.resolve("first"))){
            vault.create(pass,factor);
            vault.add(new VaultStore.Fields("Fictional resume","Employment","Resume","","",List.of()),"Fictional CV".getBytes(StandardCharsets.UTF_8),true);
            var draft=new ApplicationRequirements.Draft("Fictional vacancy","https://example.com/apply",List.of(new ApplicationRequirements.Item("Resume","PDF",0,200,0,0,"Fictional instruction")));
            var saved=vault.saveApplication(null,draft);assertEquals(1,vault.applications().getFirst().requirements().getFirst().candidates().size());
            backup=vault.backup();assertFalse(new String(backup,StandardCharsets.ISO_8859_1).contains("Fictional vacancy"));
            vault.lock();vault.unlock(pass,factor);assertEquals(saved.id(),vault.applications().getFirst().id());
        }
        try(var vault=new VaultStore(mapper,home.resolve("second"))){vault.restore(pass,backup,factor);vault.unlock(pass,factor);assertEquals("Fictional vacancy",vault.applications().getFirst().name());vault.deleteApplication(vault.applications().getFirst().id());assertTrue(vault.applications().isEmpty());assertEquals(1,vault.status().count());}
    }
}
