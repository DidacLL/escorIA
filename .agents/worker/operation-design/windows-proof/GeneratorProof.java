import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import com.fasterxml.jackson.databind.*;

class GeneratorProof {
    static final ObjectMapper json = new ObjectMapper();
    static final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    static String base, key;
    static final Map<String,Object> string=Map.of("type","string"), integer=Map.of("type","integer");
    static Map<String,Object> object(Map<String,Object> props) {
        return Map.of("type","object","properties",props,"required",new ArrayList<>(props.keySet()),"additionalProperties",false);
    }
    static void request(String task,String prompt,Map<String,Object> schema,int maxTokens) throws Exception {
        var body=Map.of("messages",List.of(Map.of("role","user","content",prompt)),
            "chat_template_kwargs",Map.of("enable_thinking",false),"temperature",0,"max_tokens",maxTokens,
            "response_format",Map.of("type","json_schema","json_schema",Map.of("name","answer","schema",schema)));
        var req=HttpRequest.newBuilder(URI.create(base+"/v1/chat/completions")).timeout(Duration.ofSeconds(45))
            .header("Authorization","Bearer "+key).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        long start=System.nanoTime();
        var pending=client.sendAsync(req,HttpResponse.BodyHandlers.ofString());
        long unrelated=CompletableFuture.supplyAsync(()->"independent".codePoints().count()).get(2,TimeUnit.SECONDS);
        var response=pending.get(48,TimeUnit.SECONDS);
        if(response.statusCode()!=200) {System.out.println(task+" HTTP "+response.statusCode()+" "+response.body().substring(0,Math.min(350,response.body().length())));return;}
        var root=json.readTree(response.body());var choice=root.required("choices").get(0);
        var content=choice.required("message").path("content").asText();
        System.out.printf("%s finish=%s tokens=%d ms=%d unrelated=%d output=%s%n",task,choice.path("finish_reason").asText(),root.path("usage").path("completion_tokens").asInt(),(System.nanoTime()-start)/1000000,unrelated,content);
    }
    public static void main(String[] args) throws Exception {
        int port; try(var free=new java.net.ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=free.getLocalPort();}
        key=UUID.randomUUID().toString();base="http://127.0.0.1:"+port;
        long start=System.nanoTime();
        var child=new ProcessBuilder("llama/llama-server.exe","-m","qwen.gguf","--host","127.0.0.1","--port",String.valueOf(port),
            "--api-key",key,"-ngl","0","--ctx-size","4096","--parallel","1","--threads","4","--no-context-shift")
            .redirectErrorStream(true).redirectOutput(Path.of("server-private.log").toFile()).start();
        Files.writeString(Path.of("child.pid"),String.valueOf(child.pid()));
        try {
            boolean ready=false;
            while(child.isAlive() && System.nanoTime()-start<60_000_000_000L) {
                try {ready=client.send(HttpRequest.newBuilder(URI.create(base+"/health")).timeout(Duration.ofSeconds(2)).header("Authorization","Bearer "+key).build(),HttpResponse.BodyHandlers.discarding()).statusCode()==200;}
                catch(java.io.IOException ignored) {}
                if(ready)break;Thread.sleep(120);
            }
            if(!ready)throw new IllegalStateException("server failed readiness; alive="+child.isAlive());
            System.out.println("ready_ms="+(System.nanoTime()-start)/1000000);
            if (args.length == 1 && args[0].equals("selection")) { SelectionCases.run(); return; }
            var textSchema=object(Map.of("text",string));
            var extract=object(Map.of("matches",Map.of("type","array","items",object(Map.of("candidateId",integer,"quote",string)))));
            String[] source={"The train leaves at 09:15. The platform is unconfirmed.","El tren sale a las 09:15. El andén está por confirmar.","El tren surt a les 09:15. L'andana està per confirmar."};
            String[] lang={"English","Spanish","Catalan"};
            for(int i=0;i<source.length;i++) {
                String data=source[i];
                request(lang[i]+" extraction","Select the departure time as an exact quote from candidate 1. Use candidateId 1 and quote only the time. Candidate 1: "+data,extract,96);
                request(lang[i]+" summary","Summarize in "+lang[i]+" in at most 100 characters. Preserve departure time and uncertainty about the platform. Source: "+data,textSchema,128);
                request(lang[i]+" rewrite","Rephrase as one concise polite announcement in "+lang[i]+", retaining the time and the uncertainty. Source: "+data,textSchema,128);
            }
            request("absent evidence","Select exact quotes about ticket prices from candidate 1. Return empty matches if absent. Candidate 1: "+source[0],extract,96);
            request("truncation","Summarize all details. "+source[0],textSchema,1);
        } finally {child.destroy(); if(!child.waitFor(4,TimeUnit.SECONDS)){child.destroyForcibly();child.waitFor(5,TimeUnit.SECONDS);} System.out.println("owned server stopped="+!child.isAlive());}
    }
}