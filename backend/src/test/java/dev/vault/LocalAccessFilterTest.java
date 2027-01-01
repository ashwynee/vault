package dev.vault;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;
class LocalAccessFilterTest {
 @Test void blocksMissingTokenAndForeignOrigin()throws Exception{
    var filter=new LocalAccessFilter();
    var req=new MockHttpServletRequest("GET","/api/status");req.addHeader("Host","127.0.0.1:8765");
    var res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(403,res.getStatus());
    req=new MockHttpServletRequest("GET","/api/bootstrap");req.addHeader("Host","127.0.0.1:8765");req.addHeader("Origin","https://foreign.invalid");
    res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(403,res.getStatus());
 }
 @Test void allowsLocalCapabilityAndRejectsWrongHost()throws Exception{
    var filter=new LocalAccessFilter();
    var req=new MockHttpServletRequest("GET","/api/status");req.addHeader("Host","127.0.0.1:8765");req.addHeader("X-Vault-Token",filter.token());
    var res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(200,res.getStatus());
    req=new MockHttpServletRequest("GET","/api/bootstrap");req.addHeader("Host","attacker.invalid");
    res=new MockHttpServletResponse();filter.doFilter(req,res,new MockFilterChain());assertEquals(403,res.getStatus());
 }
}
