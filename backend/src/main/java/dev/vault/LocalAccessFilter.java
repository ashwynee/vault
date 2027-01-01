package dev.vault;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** The browser gets an ephemeral capability only from the same-origin loopback server. */
@Component
public class LocalAccessFilter implements Filter {
    private final String token=Base64.getUrlEncoder().withoutPadding().encodeToString(VaultCrypto.random(32));
    String token(){return token;}
    @Override public void doFilter(ServletRequest req,ServletResponse res,FilterChain chain) throws IOException,ServletException {
        var r=(HttpServletRequest)req;var w=(HttpServletResponse)res;
        w.setHeader("Cache-Control","no-store");w.setHeader("X-Content-Type-Options","nosniff");
        w.setHeader("Referrer-Policy","no-referrer");w.setHeader("X-Frame-Options","DENY");
        w.setHeader("Content-Security-Policy","default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' blob: data:; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");
        String host=r.getHeader("Host"),origin=r.getHeader("Origin"),site=r.getHeader("Sec-Fetch-Site");
        if(!("127.0.0.1:8765".equals(host)||"localhost:8765".equals(host))|| (origin!=null&&!origin.equals("http://"+host))||"cross-site".equals(site)||"same-site".equals(site)){w.sendError(403);return;}
        if((r.getRequestURI().startsWith("/api/")&&!r.getRequestURI().equals("/api/bootstrap"))||(!r.getMethod().equals("GET")&&!r.getMethod().equals("HEAD"))){
            String provided=r.getHeader("X-Vault-Token");
            if(provided==null||!MessageDigest.isEqual(token.getBytes(StandardCharsets.US_ASCII),provided.getBytes(StandardCharsets.US_ASCII))){w.sendError(403);return;}
            if(r.getMethod().equals("POST")||r.getMethod().equals("PUT")){
                long limit=r.getRequestURI().equals("/api/restore")?72L*1024*1024:12L*1024*1024;
                if(r.getContentLengthLong()<0||r.getContentLengthLong()>limit){w.sendError(413);return;}
                if(r.getContentType()==null||!r.getContentType().startsWith("application/json")){w.sendError(415);return;}
            }
        }
        chain.doFilter(req,res);
    }
}
