class CombinedProof {
    public static void main(String[] args) throws Exception {
        if(args[0].equals("encoder-first")) encoder();
        RecognitionProof.ocr("eng","Invoice number 123");
        RecognitionProof.main(new String[]{"speech"});
        if(args[0].equals("speech-first")) encoder();
    }
    static void encoder() throws Exception {try(var e=new EncoderProof(2)){System.out.println("combined encoder dims="+e.encode("query: prova").values().length);}}
}