package dev.vault;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.*;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
class LocalAccessFilterTest {
 @TempDir Path home;
 @Test void blocksMissingTokenAndForeignOrigin()throws Exception{
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("first"))){
        var filter=new LocalAccessFilter(store);
        var req=new MockHttpServletRequest("GET","/api/status");req.addHeader("Host","127.0.0.1:8765");
        var res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(403,res.getStatus());
        req=new MockHttpServletRequest("GET","/api/bootstrap");req.addHeader("Host","127.0.0.1:8765");req.addHeader("Origin","https://foreign.invalid");
        res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(403,res.getStatus());
    }
 }
 @Test void requiresUnlockSessionForDocuments()throws Exception{
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("second"))){
        store.create("synthetic test passphrase",new byte[32]);var filter=new LocalAccessFilter(store);
        var req=new MockHttpServletRequest("GET","/api/documents");req.addHeader("Host","127.0.0.1:8765");req.addHeader("X-Vault-Token",filter.token());
        var res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(401,res.getStatus());
        req=new MockHttpServletRequest("GET","/api/documents");req.addHeader("Host","127.0.0.1:8765");req.addHeader("X-Vault-Token",filter.token());req.addHeader("X-Vault-Session",store.sessionToken());
        res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(200,res.getStatus());
    }
 }
 @Test void allowsLocalStatusAndRejectsWrongHost()throws Exception{
    try(var store=new VaultStore(new ObjectMapper(),home.resolve("third"))){
        var filter=new LocalAccessFilter(store);
        var req=new MockHttpServletRequest("GET","/api/status");req.addHeader("Host","127.0.0.1:8765");req.addHeader("X-Vault-Token",filter.token());
        var res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(200,res.getStatus());
        req=new MockHttpServletRequest("GET","/api/bootstrap");req.addHeader("Host","attacker.invalid");
        res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(403,res.getStatus());
    }
 }
}
