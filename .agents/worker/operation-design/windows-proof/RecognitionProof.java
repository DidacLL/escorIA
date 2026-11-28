import com.sun.jna.*;
import com.fasterxml.jackson.databind.*;
import net.sourceforge.tess4j.*;
import net.sourceforge.tess4j.ITessAPI.TessBaseAPI;
import java.awt.*;
import java.awt.image.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.sound.sampled.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.rendering.PDFRenderer;

class RecognitionProof {
    static final ObjectMapper json = new ObjectMapper();
    interface Vosk extends Library {
        Pointer vosk_model_new(String path);
        void vosk_model_free(Pointer model);
        Pointer vosk_recognizer_new(Pointer model,float rate);
        void vosk_recognizer_free(Pointer rec);
        void vosk_recognizer_set_words(Pointer rec,int enabled);
        int vosk_recognizer_accept_waveform(Pointer rec,byte[] pcm,int n);
        String vosk_recognizer_result(Pointer rec);
        String vosk_recognizer_final_result(Pointer rec);
    }
    static long now(){return System.nanoTime();}
    static long ms(long start){return (now()-start)/1_000_000;}
    static BufferedImage page(String text) throws Exception {
        try(var doc=new PDDocument()) {
            var page=new PDPage(); doc.addPage(page);
            try(var stream=new PDPageContentStream(doc,page)) {
                stream.beginText(); stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),24);
                stream.newLineAtOffset(40,680); stream.showText(text); stream.endText();
            }
            return new PDFRenderer(doc).renderImageWithDPI(0,144);
        }
    }
    static void ocr(String lang,String reference) throws Exception {
        long start=now(); var raster=page(reference);
        var gray=new BufferedImage(raster.getWidth(),raster.getHeight(),BufferedImage.TYPE_BYTE_GRAY);
        var g=gray.createGraphics(); g.setColor(Color.WHITE);g.fillRect(0,0,gray.getWidth(),gray.getHeight());
        g.drawImage(raster,0,0,null);g.dispose();
        var bytes=((DataBufferByte)gray.getRaster().getDataBuffer()).getData();
        var buffer=ByteBuffer.allocateDirect(bytes.length); buffer.put(bytes).flip();
        var api=TessAPI.INSTANCE; var handle=api.TessBaseAPICreate();
        try {
            if(api.TessBaseAPIInit2(handle,Path.of(".").toAbsolutePath().normalize().toString(),lang,1)!=0) throw new IOException("Tesseract init "+lang);
            api.TessBaseAPISetPageSegMode(handle,6);
            api.TessBaseAPISetImage(handle,buffer,gray.getWidth(),gray.getHeight(),1,gray.getWidth());
            if(api.TessBaseAPIRecognize(handle,null)!=0) throw new IOException("recognition");
            Pointer words=api.TessBaseAPIGetUTF8Text(handle), tsv=api.TessBaseAPIGetTsvText(handle,0);
            try {
                String text=words.getString(0,"UTF-8").strip(); int count=0;
                for(String row:tsv.getString(0,"UTF-8").split("\\R")) {
                    String[] fields=row.split("\\t",12); if(!fields[0].equals("5")) continue;
                    int x=Integer.parseInt(fields[6]), y=Integer.parseInt(fields[7]), w=Integer.parseInt(fields[8]), h=Integer.parseInt(fields[9]);
                    if(x<0||y<0||w<=0||h<=0||x+w>gray.getWidth()||y+h>gray.getHeight()) throw new AssertionError("bad OCR location");
                    count++;
                }
                System.out.printf("OCR %s text=%s exact=%s boxes=%d time_ms=%d%n",lang,text,text.equals(reference),count,ms(start));
                if(!reference.isBlank() && count==0) throw new AssertionError("no OCR words");
            } finally {if(words!=null)api.TessDeleteText(words);if(tsv!=null)api.TessDeleteText(tsv);}
        } finally {api.TessBaseAPIDelete(handle);java.lang.ref.Reference.reachabilityFence(buffer);}
    }
    static void transcribe(Vosk api,String folder,byte[] pcm) throws Exception {
        long start=now(); Pointer model=api.vosk_model_new(Path.of(folder).toAbsolutePath().toString());
        if(model==null) throw new IOException("Vosk model failed "+folder);
        try {
            var rec=api.vosk_recognizer_new(model,16000); if(rec==null) throw new IOException("Vosk recognizer");
            try {
                api.vosk_recognizer_set_words(rec,1);
                var results=new ArrayList<String>();
                for(int pos=0;pos<pcm.length;pos+=8000) {
                    byte[] chunk=Arrays.copyOfRange(pcm,pos,Math.min(pos+8000,pcm.length));
                    int status=api.vosk_recognizer_accept_waveform(rec,chunk,chunk.length);
                    if(status==1) results.add(api.vosk_recognizer_result(rec));
                    else if(status!=0) throw new IOException("native status "+status);
                }
                results.add(api.vosk_recognizer_final_result(rec));
                double prior=0; int count=0; var utterances=new ArrayList<String>();
                for(var raw:results) {
                    var result=json.readTree(raw);String text=result.required("text").asText();
                    if(!text.isBlank()) utterances.add(text);
                    for(var word:result.path("result")) {
                        double from=word.required("start").asDouble(), to=word.required("end").asDouble();
                        if(from+0.001<prior||to<from||to>pcm.length/32000.0+0.1) throw new AssertionError("invalid word time");
                        prior=to; count++;
                    }
                }
                System.out.printf("speech %s utterances=%s words=%d last_s=%.2f audio_s=%.2f time_ms=%d%n",folder,utterances,count,prior,pcm.length/32000.0,ms(start));
            } finally {api.vosk_recognizer_free(rec);}
        } finally {api.vosk_model_free(model);}
    }
    static byte[] pcm(File file) throws Exception {
        try(var audio=AudioSystem.getAudioInputStream(file)) {
            var data=audio.readAllBytes();
            if(data.length!=audio.getFrameLength()*audio.getFormat().getFrameSize()) throw new EOFException();
            return data;
        }
    }
    static void media() throws Exception {
        var target=new AudioFormat(16000,16,1,true,false);
        for(int rate:new int[]{44100,48000}) {
            var format=new AudioFormat(rate,16,2,true,false);
            try(var source=new AudioInputStream(new ByteArrayInputStream(new byte[rate*4]),format,rate);
                var converted=AudioSystem.getAudioInputStream(target,source)) {
                System.out.println("1s stereo "+rate+" -> mono 16k frames="+converted.readAllBytes().length/2);
            }
        }
        byte[] wav=Files.readAllBytes(Path.of("test.wav"));
        Files.write(Path.of("short.wav"),Arrays.copyOf(wav,wav.length-12));
        try { pcm(new File("short.wav")); throw new AssertionError("short data passed"); } catch(EOFException expected) { System.out.println("truncated WAV rejected by source frame count"); }
    }
    public static void main(String[] args) throws Exception {
        if(args[0].equals("ocr")){
            ocr("eng","Invoice number 123");ocr("spa","Mañana llega el avión");ocr("cat","Demà arriba el camió");
            ocr("eng+spa+cat","");ocr("eng","Invoice number 123");
            try {ocr("proof_missing","Test"); throw new AssertionError();} catch(IOException expected) {System.out.println("absent OCR model rejected");}
        } else {
            media();
            var api=Native.load(Path.of("native-speech/win32-x86-64/libvosk.dll").toAbsolutePath().toString(),Vosk.class,Map.of(Library.OPTION_STRING_ENCODING,"UTF-8"));
            if(api.vosk_model_new("proof_missing")!=null) throw new AssertionError("missing model");
            transcribe(api,"vosk-model-small-en-us-0.15",pcm(new File("test.wav")));
            transcribe(api,"vosk-model-small-es-0.42",pcm(new File("es_419-canonical.wav")));
            transcribe(api,"vosk-model-small-ca-0.4",pcm(new File("ca_es-canonical.wav")));
            transcribe(api,"vosk-model-small-ca-0.4",new byte[64000]);
        }
    }
}