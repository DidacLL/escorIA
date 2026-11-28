import ai.djl.huggingface.tokenizers.*;
import ai.onnxruntime.*;
import java.nio.file.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;

class EncoderProof implements AutoCloseable {
    final OrtEnvironment env=OrtEnvironment.getEnvironment();
    final OrtSession.SessionOptions opts=new OrtSession.SessionOptions();
    final HuggingFaceTokenizer tokenizer;
    final OrtSession session;
    EncoderProof(int threads) throws Exception {
        opts.setIntraOpNumThreads(threads); opts.setInterOpNumThreads(1);
        opts.addConfigEntry("session.intra_op.allow_spinning","0");
        tokenizer=HuggingFaceTokenizer.builder().optTokenizerPath(Path.of("tokenizer.json"))
            .optTruncation(false).optPadding(false).optAddSpecialTokens(true).build();
        session=env.createSession("e5.onnx",opts);
        System.out.println("inputs="+session.getInputNames()+" outputs="+session.getOutputNames());
    }
    record Vector(long[] ids,double[] values){}
    Vector encode(String text) throws Exception {
        var tokens=tokenizer.encode(text); long[] ids=tokens.getIds(),mask=tokens.getAttentionMask();
        if(ids.length>512) throw new IllegalArgumentException("overlength: "+ids.length);
        try(var input=OnnxTensor.createTensor(env,new long[][]{ids});
            var attention=OnnxTensor.createTensor(env,new long[][]{mask});
            var types=OnnxTensor.createTensor(env,new long[][]{tokens.getTypeIds()})) {
            Map<String,OnnxTensor> inputs=new HashMap<>();
            inputs.put("input_ids",input);inputs.put("attention_mask",attention);
            if(session.getInputNames().contains("token_type_ids")) inputs.put("token_type_ids",types);
            try(var result=session.run(inputs)) {
                float[][] states=((float[][][])result.get("last_hidden_state").orElseThrow().getValue())[0];
                double[] v=new double[384]; long n=0;
                for(int i=0;i<ids.length;i++) if(mask[i]==1) {n++;for(int j=0;j<v.length;j++) v[j]+=states[i][j];}
                for(int j=0;j<v.length;j++) v[j]/=n;
                double norm=Math.sqrt(dot(v,v)); if(!Double.isFinite(norm)||norm==0) throw new AssertionError("invalid vector");
                for(int j=0;j<v.length;j++) v[j]/=norm;
                return new Vector(ids,v);
            }
        }
    }
    static double dot(double[] a,double[] b){double s=0;for(int i=0;i<a.length;i++)s+=a[i]*b[i];return s;}
    public void close() throws Exception {session.close();tokenizer.close();opts.close();}
    public static void main(String[] args) throws Exception {
        int threads=Integer.parseInt(args[0]); long start=System.nanoTime();
        try(var proof=new EncoderProof(threads)){
            System.out.printf("threads=%d init_ms=%.1f%n",threads,(System.nanoTime()-start)/1e6);
            var vectors=new LinkedHashMap<String,Vector>();
            for(String text:List.of("query: Quan arriba el tren?","query: ¿Cuándo llega el tren?","query: When does the train arrive?",
                "passage: El tren arriba a les nou.","passage: La recepta porta ous i farina.","query: Who won the chess match?"))
                vectors.put(text,proof.encode(text));
            new ObjectMapper().writeValue(Path.of("vectors-"+threads+".json").toFile(),vectors);
            var values=new ArrayList<>(vectors.values());
            for(int i:new int[]{0,1,2,5})System.out.printf("query %d rail=%.4f recipe=%.4f%n",i,dot(values.get(i).values,values.get(3).values),dot(values.get(i).values,values.get(4).values));
            try{proof.encode("query: "+"house ".repeat(650));throw new AssertionError("silently truncated");}catch(IllegalArgumentException expected){System.out.println(expected.getMessage());}
            long warm=System.nanoTime(); var q=proof.encode("query: tren").values;
            long prep=System.nanoTime(); var docs=new double[100][];
            for(int n=0;n<100;n++) docs[n]=proof.encode("passage: El tren arriba a les nou. Andana "+n).values;
            long scan=System.nanoTime(); double best=-1;for(var x:docs)best=Math.max(best,dot(q,x));
            System.out.printf("warm_ms=%.1f prepare100_ms=%.1f scan_ms=%.3f best=%.4f%n",(prep-warm)/1e6,(scan-prep)/1e6,(System.nanoTime()-scan)/1e6,best);
        }
    }
}