package dev.vault;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.*;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.rendering.PDFRenderer;
import java.util.*;

/** Runs in the bounded document worker; never changes original files. */
final class DocumentConverter {
    record Options(String format,int width,int height,int minBytes,int maxBytes,int page) {
        Options {
            if(!Set.of("JPG","PNG","PDF","TXT").contains(format)||width<0||height<0||width>1600||height>1600||
                (width==0)!=(height==0)||minBytes<0||maxBytes<1||maxBytes>VaultStore.MAX_FILE||minBytes>maxBytes||page<1||page>500||
                ((format.equals("PDF")||format.equals("TXT"))&&width!=0))
                throw new IllegalArgumentException("Choose valid output format, dimensions (both or neither, up to 1600 px), and byte range (up to 8 MiB).");
        }
    }
    static byte[] convert(byte[] source,Options o)throws IOException {
        String input=DocumentExtractor.format(source);
        if(input.equals(o.format)&&o.width==0&&source.length>=o.minBytes&&source.length<=o.maxBytes)return source.clone();
        if(input.equals("TXT")||o.format.equals("TXT"))throw new IOException("Text conversion not supported");
        if(input.equals("PDF")){
            try(PDDocument pdf=Loader.loadPDF(source)){
                int pages=pdf.getNumberOfPages();
                if(pages<1||pages>500||(!o.format.equals("PDF")&&o.page>pages))throw new IOException("Invalid pages");
                var r=new PDFRenderer(pdf);r.setSubsamplingAllowed(true);
                if(o.format.equals("PDF")){
                    if(pages>20)throw new IOException("PDF conversion limited to 20 pages");
                    for(double scale:new double[]{1,.8,.6,.45,.3}){
                        for(float q:new float[]{.85f,.65f,.45f,.25f}){
                            try(PDDocument out=new PDDocument()){
                                for(int i=0;i<pages;i++){
                                    BufferedImage image=render(pdf,r,i,scale);
                                    var box=pdf.getPage(i).getCropBox();
                                    float w=box.getWidth(),h=box.getHeight();
                                    if(pdf.getPage(i).getRotation()%180!=0){float tmp=w;w=h;h=tmp;}
                                    addPage(out,image,w,h,q);image.flush();
                                }
                                byte[] data=save(out);
                                if(inRange(data,o))return data;
                            }
                        }
                    }
                    throw new IOException("Size target not reached");
                }
                return imageOutput(render(pdf,r,o.page-1,1),o);
            }
        }
        BufferedImage img=DocumentWorker.rasterImage(source);
        if(!o.format.equals("PDF"))return imageOutput(img,o);
        for(double scale:new double[]{1,.8,.6,.45,.3}){
            BufferedImage resized=fit(img,Math.max(1,(int)(img.getWidth()*scale)),Math.max(1,(int)(img.getHeight()*scale)));
            try{
                for(float q:new float[]{.95f,.8f,.6f,.4f,.2f}){
                    try(PDDocument out=new PDDocument()){
                        addPage(out,resized,img.getWidth(),img.getHeight(),q);
                        byte[] data=save(out);if(inRange(data,o))return data;
                    }
                }
            }finally{resized.flush();}
        }
        throw new IOException("Size target not reached");
    }
    private static BufferedImage render(PDDocument pdf,PDFRenderer r,int i,double scale)throws IOException{
        var box=pdf.getPage(i).getCropBox();float w=box.getWidth(),h=box.getHeight();
        if(!Float.isFinite(w)||!Float.isFinite(h)||w<=0||h<=0)throw new IOException("Invalid dimensions");
        return r.renderImage(i,(float)(Math.min(2.2,1600/Math.max(w,h))*scale));
    }
    private static void addPage(PDDocument pdf,BufferedImage image,float w,float h,float quality)throws IOException{
        PDPage page=new PDPage(new PDRectangle(w,h));pdf.addPage(page);
        var jpeg=JPEGFactory.createFromImage(pdf,image,quality);
        try(var content=new PDPageContentStream(pdf,page)){content.drawImage(jpeg,0,0,w,h);}
    }
    private static byte[] save(PDDocument doc)throws IOException{var out=new ByteArrayOutputStream();doc.save(out);return out.toByteArray();}
    private static boolean inRange(byte[] data,Options o){return data.length>=o.minBytes&&data.length<=o.maxBytes;}
    private static BufferedImage fit(BufferedImage src,int w,int h){
        BufferedImage dest=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);Graphics2D g=dest.createGraphics();
        try{g.setColor(Color.WHITE);g.fillRect(0,0,w,h);g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            double s=Math.min(w/(double)src.getWidth(),h/(double)src.getHeight());int x=Math.max(1,(int)Math.round(src.getWidth()*s)),y=Math.max(1,(int)Math.round(src.getHeight()*s));
            g.drawImage(src,(w-x)/2,(h-y)/2,x,y,null);}finally{g.dispose();}
        return dest;
    }
    private static byte[] imageOutput(BufferedImage src,Options o)throws IOException{
        for(double scale:new double[]{1,.85,.7,.55,.4,.25,.15}){
            int w=o.width>0?o.width:Math.max(1,(int)(src.getWidth()*scale));
            int h=o.height>0?o.height:Math.max(1,(int)(src.getHeight()*scale));
            BufferedImage img=fit(src,w,h);
            try{
                if(o.format.equals("PNG")){var out=new ByteArrayOutputStream();ImageIO.write(img,"PNG",out);byte[] b=out.toByteArray();if(inRange(b,o))return b;}
                else for(float q:new float[]{1,.95f,.85f,.7f,.55f,.4f,.25f,.12f,.05f}){
                    var out=new ByteArrayOutputStream();var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
                    try(ImageOutputStream stream=ImageIO.createImageOutputStream(out)){writer.setOutput(stream);var param=writer.getDefaultWriteParam();param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);param.setCompressionQuality(q);writer.write(null,new IIOImage(img,null,null),param);}finally{writer.dispose();}
                    byte[] b=out.toByteArray();if(inRange(b,o))return b;
                }
            }finally{img.flush();}
            if(o.width>0)break;
        }
        throw new IOException("Size target not reached");
    }
}
