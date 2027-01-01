package dev.vault;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.*;
import javax.swing.text.*;
import javax.swing.text.html.*;
import javax.swing.text.html.parser.ParserDelegator;

/** Public-page reader and conservative, editable document-requirement suggestions. */
final class ApplicationRequirements {
    record Item(String name,String format,int minKb,int maxKb,int width,int height,String evidence) {}
    record Draft(String name,String url,List<Item> items) {}
    record Saved(String id,String name,String url,List<Item> items) {}
    record Match(Item item,List<VaultStore.Summary> candidates) {}
    record View(String id,String name,String url,List<Match> requirements) {}
    private static final Map<String,String> ALIASES=new LinkedHashMap<>();
    static{
        ALIASES.put("passport(?:[- ]size[d]?)? (?:photo(?:graph)?|picture)|recent photograph|passport photo|candidate photo|photograph|photo upload|upload (?:a |your )?photo|photo","Photograph");
        ALIASES.put("signature|signed specimen","Signature");
        ALIASES.put("aadhaar|aadhar|identity proof|id proof|national id","Identity proof");
        ALIASES.put("passport(?![- ]size| photo| picture)","Passport");
        ALIASES.put("pan card","PAN card");
        ALIASES.put("rank card|rankcard|score card|scorecard","Rank card");
        ALIASES.put("mark ?sheets?|transcripts?|academic records","Transcript");
        ALIASES.put("degree certificate|graduation certificate|provisional certificate","Degree certificate");
        ALIASES.put("resume|résumé|curriculum vitae|\\bcv\\b","Resume");
        ALIASES.put("offer letter","Offer letter");
        ALIASES.put("internship certificate","Internship certificate");
        ALIASES.put("experience certificate|employment certificate","Experience certificate");
        ALIASES.put("birth certificate","Birth certificate");
        ALIASES.put("income certificate","Income certificate");
        ALIASES.put("caste certificate|category certificate","Category certificate");
        ALIASES.put("domicile certificate|residence certificate","Domicile certificate");
        ALIASES.put("disability certificate","Disability certificate");
        ALIASES.put("bank statement","Bank statement");
        ALIASES.put("address proof|proof of address","Address proof");
        ALIASES.put("insurance policy","Insurance policy");
        ALIASES.put("medical bill","Medical bill");
        ALIASES.put("claim form","Claim form");
        ALIASES.put("receipt","Receipt");
        ALIASES.put("recommendation letter|letter of recommendation","Recommendation letter");
        ALIASES.put("statement of purpose","Statement of purpose");
    }
    static List<Item> suggest(String text){
        if(text==null||text.length()>100_000)throw new IllegalArgumentException("Paste up to 100,000 characters of requirements.");
        Map<String,Item> items=new LinkedHashMap<>();
        for(String raw:text.split("[\\r\\n;•]+")){
            String line=raw.strip().replaceAll("\\s+"," ");if(line.isEmpty()||line.length()>1800)continue;
            long namedCount=ALIASES.keySet().stream().filter(a->Pattern.compile("(?i)(?<![\\p{L}])(?:"+a+")(?![\\p{L}])").matcher(line).find()).count();
            // Evidence is a suggestion, not an assertion of official requirements.
            for(var alias:ALIASES.entrySet()){
                if(!Pattern.compile("(?i)(?<![\\p{L}])(?:"+alias.getKey()+")(?![\\p{L}])").matcher(line).find())continue;
                String format="";
                var fm=Pattern.compile("(?i)\\b(pdf|jpe?g|png|txt)\\b").matcher(line);Set<String> formats=new HashSet<>();
                while(fm.find())formats.add(fm.group().toUpperCase(Locale.ROOT).replace("JPEG","JPG"));
                if(formats.size()==1)format=formats.iterator().next();
                int min=0,max=0,w=0,h=0;
                var range=Pattern.compile("(?i)(\\d+(?:\\.\\d+)?)\\s*(kb|mb)?\\s*(?:-|–|to)\\s*(\\d+(?:\\.\\d+)?)\\s*(kb|mb)\\b").matcher(line);
                if(range.find()){min=size(range.group(1),range.group(2)==null?range.group(4):range.group(2));max=size(range.group(3),range.group(4));if(min>max){min=0;max=0;}}
                else{
                    var upper=Pattern.compile("(?i)(?:max(?:imum)?(?:\\s+(?:file )?size)?|up to|under|less than|not exceed(?:ing)?|at most|within)\\s*[:=]?\\s*(\\d+(?:\\.\\d+)?)\\s*(kb|mb)\\b").matcher(line);
                    if(upper.find())max=size(upper.group(1),upper.group(2));
                    var lowerBound=Pattern.compile("(?i)(?:min(?:imum)?(?:\\s+(?:file )?size)?|at least)\\s*[:=]?\\s*(\\d+(?:\\.\\d+)?)\\s*(kb|mb)\\b").matcher(line);
                    if(lowerBound.find())min=size(lowerBound.group(1),lowerBound.group(2));
                }
                var dims=Pattern.compile("(?i)\\b(\\d{1,4})\\s*[x×]\\s*(\\d{1,4})\\s*(?:px|pixels)\\b").matcher(line);
                if(dims.find()){w=Integer.parseInt(dims.group(1));h=Integer.parseInt(dims.group(2));}
                if(w>1600||h>1600){w=0;h=0;}
                if(max>8192||min>8192||max!=0&&min>max){min=0;max=0;}
                if(format.equals("PDF")||format.equals("TXT")){w=0;h=0;}
                if(namedCount>1){format="";min=0;max=0;w=0;h=0;}
                var item=new Item(alias.getValue(),format,min,max,w,h,line.substring(0,Math.min(500,line.length())));
                Item old=items.get(item.name);
                if(old==null||score(item)>score(old))items.put(item.name,item);
            }
        }
        return List.copyOf(items.values());
    }
    private static int score(Item i){return (i.maxKb>0?2:0)+(i.minKb>0?1:0)+(i.width>0?2:0)+(!i.format.isBlank()?1:0);}
    private static int size(String n,String unit){return (int)Math.round(Double.parseDouble(n)*(unit.equalsIgnoreCase("mb")?1000:1));}
    static boolean matches(Item item,VaultStore.Summary d){
        String n=item.name.toLowerCase(Locale.ROOT).strip();
        String hay=(d.type()+" "+d.title()+" "+String.join(" ",d.tags())).toLowerCase(Locale.ROOT);
        if(hay.contains(n))return true;
        return ALIASES.entrySet().stream().anyMatch(a->a.getValue().equalsIgnoreCase(item.name)&&Pattern.compile("(?i)(?<![\\p{L}])(?:"+a.getKey()+")(?![\\p{L}])").matcher(hay).find());
    }
    static URI publicUri(String input){
        try{
            URI uri=new URI(input);
            if(input.length()>2048||!uri.isAbsolute()||!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||
                (uri.getPort()!=-1&&uri.getPort()!=443)||uri.getHost().length()>253||uri.getHost().contains(":")||!uri.getHost().contains(".")||
                uri.getRawPath()!=null&&uri.getRawPath().contains("\\")||input.chars().anyMatch(Character::isISOControl))throw new Exception();
            return uri;
        }catch(Exception ex){throw new IllegalArgumentException("Use a public HTTPS URL (no login credentials or custom ports).");}
    }
    // IPv4-only, reject private, loopback, multicast, reserved, documentation, benchmark and carrier-grade NAT ranges.
    static boolean publicAddress(InetAddress addr){
        byte[] a=addr.getAddress();if(a.length!=4)return false;
        int x=a[0]&255,y=a[1]&255,z=a[2]&255;
        return !addr.isAnyLocalAddress()&&!addr.isLoopbackAddress()&&!addr.isLinkLocalAddress()&&!addr.isSiteLocalAddress()&&!addr.isMulticastAddress()
            &&x!=0&&x!=10&&x!=127&&x<224&&!(x==100&&y>=64&&y<=127)&&!(x==169&&y==254)&&!(x==172&&y>=16&&y<=31)
            &&!(x==192&&(y==0||y==168||y==88||y==31||y==52||y==175))&&!(x==198&&(y==18||y==19||y==51&&z==100))&&!(x==203&&y==0&&z==113);
    }
    // The actual connection is made to the checked address, not a second DNS lookup.
    // TLS verifies the original hostname; never follows redirects to private networks.
    static String fetch(String raw)throws Exception{
        URI uri=publicUri(raw);
        for(int redirects=0;redirects<=3;redirects++){
            String host=uri.getHost();InetAddress[] all=InetAddress.getAllByName(host);
            InetAddress address=Arrays.stream(all).filter(ApplicationRequirements::publicAddress).findFirst().orElseThrow(()->new IOException("Public IPv4 required"));
            try(Socket tcp=new Socket()){
                tcp.connect(new InetSocketAddress(address,443),3000);tcp.setSoTimeout(3500);
                try(SSLSocket tls=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(tcp,host,443,true)){
                    var params=tls.getSSLParameters();params.setEndpointIdentificationAlgorithm("HTTPS");tls.setSSLParameters(params);tls.startHandshake();
                    String path=uri.getRawPath();if(path==null||path.isEmpty())path="/";if(uri.getRawQuery()!=null)path+="?"+uri.getRawQuery();
                    var out=tls.getOutputStream();out.write(("GET "+path+" HTTP/1.1\r\nHost: "+host+"\r\nAccept: text/html,text/plain\r\nAccept-Encoding: identity\r\nUser-Agent: VaultRequirements/0.5\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.flush();
                    var in=new BufferedInputStream(tls.getInputStream());String status=line(in,2048);String[] parts=status.split(" ",3);if(parts.length<2||!parts[0].startsWith("HTTP/1."))throw new IOException();
                    int code=Integer.parseInt(parts[1]);Map<String,String> headers=new HashMap<>();int total=0;
                    for(;;){String h=line(in,8192);total+=h.length();if(total>32768)throw new IOException();if(h.isEmpty())break;int sep=h.indexOf(':');if(sep<1)throw new IOException();headers.merge(h.substring(0,sep).toLowerCase(Locale.ROOT),h.substring(sep+1).strip(),(a,b)->a+","+b);}
                    if(Set.of(301,302,303,307,308).contains(code)){uri=publicUri(uri.resolve(headers.getOrDefault("location","")).toString());continue;}
                    if(code!=200||!headers.getOrDefault("content-encoding","identity").equalsIgnoreCase("identity"))throw new IOException();
                    String type=headers.getOrDefault("content-type","").toLowerCase(Locale.ROOT);
                    if(!type.startsWith("text/html")&&!type.startsWith("text/plain"))throw new IOException();
                    byte[] body=readBody(in,headers);
                    String text=new String(body,StandardCharsets.UTF_8);
                    return type.startsWith("text/html")?htmlText(text):text.substring(0,Math.min(24_000,text.length()));
                }
            }
        }
        throw new IOException("Redirect limit");
    }
    private static String line(InputStream in,int max)throws IOException{
        var out=new ByteArrayOutputStream();for(int b;(b=in.read())!=-1;){if(b==10)return out.toString(StandardCharsets.US_ASCII).replaceFirst("\\r$","");if(out.size()>=max)throw new IOException();out.write(b);}throw new EOFException();
    }
    private static byte[] readBody(InputStream in,Map<String,String> h)throws IOException{
        int max=1_048_576;var result=new ByteArrayOutputStream();
        if("chunked".equalsIgnoreCase(h.get("transfer-encoding"))){
            for(;;){int n=Integer.parseUnsignedInt(line(in,128).split(";",2)[0].strip(),16);if(n==0)break;if(n<0||n>max-result.size())throw new IOException();byte[] b=in.readNBytes(n);if(b.length!=n||!line(in,2).isEmpty())throw new IOException();result.write(b);}
        }else{
            int n=h.containsKey("content-length")?Integer.parseInt(h.get("content-length")):max+1;
            if(n<0||n>max+1)throw new IOException();byte[] b=in.readNBytes(n);if(b.length>max||h.containsKey("content-length")&&b.length!=n)throw new IOException();result.write(b);
        }
        return result.toByteArray();
    }
    static String htmlText(String html)throws IOException{
        var result=new StringBuilder();
        new ParserDelegator().parse(new StringReader(html),new HTMLEditorKit.ParserCallback(){
            private void boundary(){if(result.length()<24_000)result.append('\n');}
            @Override public void handleText(char[] text,int pos){if(result.length()<24_000)result.append(text,0,Math.min(text.length,24_000-result.length())).append(' ');}
            @Override public void handleStartTag(HTML.Tag tag,MutableAttributeSet a,int pos){if((tag.isBlock()&&tag!=HTML.Tag.TD&&tag!=HTML.Tag.TH)||tag==HTML.Tag.TR)boundary();}
            @Override public void handleEndTag(HTML.Tag tag,int pos){if((tag.isBlock()&&tag!=HTML.Tag.TD&&tag!=HTML.Tag.TH)||tag==HTML.Tag.TR)boundary();}
            @Override public void handleSimpleTag(HTML.Tag tag,MutableAttributeSet a,int pos){if(tag==HTML.Tag.BR)boundary();}
        },true);
        return result.toString().strip();
    }
}
