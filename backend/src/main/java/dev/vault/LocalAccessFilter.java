package dev.vault;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Set;

@Component
public class LocalAccessFilter implements Filter {
    private final VaultStore store;
    private final String token=Base64.getUrlEncoder().withoutPadding().encodeToString(VaultCrypto.random(32));
    private static final Set<String> PUBLIC=Set.of("/api/bootstrap","/api/status","/api/create","/api/unlock","/api/restore");
    LocalAccessFilter(VaultStore store){this.store=store;}
    String token(){return token;}
    @Override public void doFilter(ServletRequest req,ServletResponse res,FilterChain chain) throws IOException,ServletException{
        var r=(HttpServletRequest)req;var w=(HttpServletResponse)res;
        w.setHeader("Cache-Control","no-store");w.setHeader("Pragma","no-cache");w.setHeader("X-Content-Type-Options","nosniff");
        w.setHeader("Referrer-Policy","no-referrer");w.setHeader("X-Frame-Options","DENY");
        w.setHeader("Cross-Origin-Resource-Policy","same-origin");w.setHeader("Cross-Origin-Opener-Policy","same-origin");
        w.setHeader("Permissions-Policy","camera=(), microphone=(), geolocation=(), payment=()");
        w.setHeader("Content-Security-Policy","default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' blob: data:; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'; worker-src 'none'");
        String host=r.getHeader("Host"),origin=r.getHeader("Origin"),site=r.getHeader("Sec-Fetch-Site"),uri=r.getRequestURI(),method=r.getMethod();
        if(!("127.0.0.1:8765".equals(host)||"localhost:8765".equals(host))||(origin!=null&&!origin.equals("http://"+host))||"cross-site".equals(site)||"same-site".equals(site)){w.sendError(403);return;}
        // Reject ambiguous path encodings rather than trusting servlet normalization.
        if(uri.contains("%")||uri.contains(";")||uri.contains("//")||uri.contains("\\")||uri.contains("/../")||uri.contains("/./")){w.sendError(400);return;}
        boolean api=uri.equals("/api")||uri.startsWith("/api/")||r.getServletPath().startsWith("/api/");
        boolean bootstrap=method.equals("GET")&&uri.equals("/api/bootstrap");
        if((api&&!bootstrap)||(!method.equals("GET")&&!method.equals("HEAD"))){
            String provided=r.getHeader("X-Vault-Token");
            if(provided==null||!MessageDigest.isEqual(token.getBytes(StandardCharsets.US_ASCII),provided.getBytes(StandardCharsets.US_ASCII))){w.sendError(403);return;}
            if(method.equals("POST")||method.equals("PUT")){
                long limit=uri.equals("/api/restore")?72L*1024*1024:12L*1024*1024;
                if(r.getContentLengthLong()<0||r.getContentLengthLong()>limit){w.sendError(413);return;}
                if(r.getContentType()==null||!r.getContentType().startsWith("application/json")){w.sendError(415);return;}
            }
        }
        // Keep authorization and handler execution atomic with session rotation and idle locking.
        if(api&&!bootstrap){
            synchronized(store){
                if(!PUBLIC.contains(uri)&&!store.validSession(r.getHeader("X-Vault-Session"))){w.sendError(401);return;}
                chain.doFilter(req,res);
            }
        }else chain.doFilter(req,res);
    }
}
