package dev.vault;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

/** Child JVM only: bounded, headless parsing/rendering over stdin/stdout; never opens user paths. */
public final class DocumentWorker {
    private static final OutputStream PROTOCOL=System.out;
    private static final int MAX_INPUT=8*1024*1024, MAX_EDGE=1600, MAX_PIXELS=20_000_000;
    public static void main(String[] args) throws Exception {
        System.setOut(System.err);
        ImageIO.setUseCache(false);
        if(args.length==0)throw new IllegalArgumentException();
        byte[] input=System.in.readNBytes(MAX_INPUT+1);
        if(input.length==0||input.length>MAX_INPUT)throw new IOException("Input limit");
        try {
            if(args[0].equals("website")){
                PROTOCOL.write(ApplicationRequirements.fetch(new String(input,StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));PROTOCOL.flush();
            }else if(args[0].equals("convert")){
                var options=new DocumentConverter.Options(args[2],Integer.parseInt(args[3]),Integer.parseInt(args[4]),Integer.parseInt(args[5]),Integer.parseInt(args[6]),Integer.parseInt(args[7]));
                byte[] converted=DocumentConverter.convert(input,options);PROTOCOL.write(converted);PROTOCOL.flush();java.util.Arrays.fill(converted,(byte)0);
            }else if(args[0].equals("image")){
                emit(1,rasterImage(input));
            }else try(PDDocument pdf=Loader.loadPDF(input)){
                int pages=pdf.getNumberOfPages();
                if(pages<1||pages>500)throw new IOException("Page limit");
                if(args[0].equals("text")){
                    var stripper=new PDFTextStripper();
                    stripper.setStartPage(1);stripper.setEndPage(Math.min(20,pages));
                    String text=stripper.getText(pdf);
                    boolean truncated=pages>20||text.length()>DocumentExtractor.TEXT_LIMIT;
                    var out=new DataOutputStream(PROTOCOL);
                    out.writeBoolean(truncated);
                    out.writeInt(pages);
                    out.write(text.substring(0,Math.min(text.length(),DocumentExtractor.TEXT_LIMIT)).getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }else if(args[0].equals("pdf")){
                    int page=Integer.parseInt(args[1]);
                    if(page<1||page>pages)throw new IOException("Invalid page");
                    var box=pdf.getPage(page-1).getCropBox();
                    float w=box.getWidth(),h=box.getHeight();
                    if(!Float.isFinite(w)||!Float.isFinite(h)||w<=0||h<=0)throw new IOException("Invalid page dimensions");
                    float scale=Math.min(2.2f,MAX_EDGE/Math.max(w,h));
                    var renderer=new PDFRenderer(pdf);renderer.setSubsamplingAllowed(true);
                    emit(pages,renderer.renderImage(page-1,scale));
                }else throw new IOException("Invalid worker operation");
            }
        } finally {java.util.Arrays.fill(input,(byte)0);}
    }
    static BufferedImage rasterImage(byte[] input)throws IOException{
        try(ImageInputStream stream=ImageIO.createImageInputStream(new ByteArrayInputStream(input))){
            var readers=ImageIO.getImageReaders(stream);
            if(!readers.hasNext())throw new IOException("Invalid image");
            ImageReader reader=readers.next();
            try{
                reader.setInput(stream,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<1||h<1||(long)w*h>MAX_PIXELS)throw new IOException("Image dimensions exceed limit");
                var param=reader.getDefaultReadParam();
                int factor=Math.max(1,(int)Math.floor(Math.max(w,h)/(double)MAX_EDGE));
                param.setSourceSubsampling(factor,factor,0,0);
                BufferedImage image=reader.read(0,param);
                double scale=Math.min(1,MAX_EDGE/(double)Math.max(image.getWidth(),image.getHeight()));
                BufferedImage safe=new BufferedImage(Math.max(1,(int)(image.getWidth()*scale)),Math.max(1,(int)(image.getHeight()*scale)),BufferedImage.TYPE_INT_RGB);
                Graphics2D g=safe.createGraphics();
                try{g.setColor(Color.WHITE);g.fillRect(0,0,safe.getWidth(),safe.getHeight());g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(image,0,0,safe.getWidth(),safe.getHeight(),null);}finally{g.dispose();image.flush();}
                return safe;
            }finally{reader.dispose();}
        }
    }
    private static void emit(int pages,BufferedImage image)throws IOException{
        if(image.getWidth()>MAX_EDGE+2||image.getHeight()>MAX_EDGE+2)throw new IOException("Render size limit");
        try{var out=new DataOutputStream(PROTOCOL);out.writeInt(pages);if(!ImageIO.write(image,"PNG",out))throw new IOException("PNG encoding failed");out.flush();}finally{image.flush();}
    }
}
