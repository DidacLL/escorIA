import java.awt.*;
import java.awt.image.*;
import java.nio.file.*;
import java.util.*;
import org.jgrapht.graph.*;
import org.jgrapht.alg.matching.MaximumWeightBipartiteMatching;

class PlatformProof {
    record Vertex(boolean left, int id) {}
    static int optimum(int[][] weights, int row, int used) {
        if (row == weights.length) return 0;
        int best = optimum(weights, row + 1, used);
        for (int col = 0; col < weights[row].length; col++) {
            if ((used & (1 << col)) == 0 && weights[row][col] > 0)
                best = Math.max(best, weights[row][col] + optimum(weights, row + 1, used | (1 << col)));
        }
        return best;
    }
    static void match(int[][] w) {
        var graph = new SimpleWeightedGraph<Vertex,DefaultWeightedEdge>(DefaultWeightedEdge.class);
        Set<Vertex> left = new HashSet<>(), right = new HashSet<>();
        for (int i=0; i<w.length; i++) { var v=new Vertex(true,i); left.add(v); graph.addVertex(v); }
        for (int j=0; j<w[0].length; j++) { var v=new Vertex(false,j); right.add(v); graph.addVertex(v); }
        for (var l:left) for(var r:right) if(w[l.id][r.id]>0)
            graph.setEdgeWeight(graph.addEdge(l,r),w[l.id][r.id]);
        var edges=new MaximumWeightBipartiteMatching<>(graph,left,right).getMatching().getEdges();
        var endpoints=new HashSet<Vertex>();
        int total=0;
        for(var edge:edges) {
            var l=graph.getEdgeSource(edge); var r=graph.getEdgeTarget(edge);
            if(!endpoints.add(l)||!endpoints.add(r)) throw new AssertionError("reused endpoint");
            total+=w[l.id][r.id];
        }
        if (total!=optimum(w,0,0)) throw new AssertionError("non-optimal weight "+total);
    }
    static void desktop() throws Exception {
        for(var device:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            var config=device.getDefaultConfiguration(); var bounds=config.getBounds();
            var target = new Window((Window)null,config);
            try {
                EventQueue.invokeAndWait(()->{
                    target.setBackground(new Color(41,113,157)); target.setAlwaysOnTop(true);
                    target.setBounds(bounds.x+80,bounds.y+80,96,96); target.setVisible(true);
                });
                var robot=new Robot(device); robot.delay(600);
                var capture=robot.createMultiResolutionScreenCapture(new Rectangle(bounds.x+96,bounds.y+96,32,32));
                for(var img:capture.getResolutionVariants()) {
                    var raster=(BufferedImage)img;
                    int rgb=raster.getRGB(raster.getWidth()/2,raster.getHeight()/2)&0xffffff;
                    System.out.printf("screen scale %.2f region 32x32 -> %dx%d target=%06x%n",config.getDefaultTransform().getScaleX(),raster.getWidth(),raster.getHeight(),rgb);
                    if(rgb!=0x29719d) throw new AssertionError("wrong screen region");
                }
            } finally {EventQueue.invokeAndWait(target::dispose);}
        }
        var cb=Toolkit.getDefaultToolkit().getSystemClipboard();
        System.out.println("system clipboard formats available="+cb.getAvailableDataFlavors().length);
    }
    public static void main(String[] args) throws Exception {
        var timer=System.nanoTime();
        match(new int[][]{{9,8},{8,0}}); match(new int[][]{{100,1},{1,0}});
        for(int mask=0;mask<512;mask++) {
            int[][] weights=new int[3][3];
            for(int bit=0;bit<9;bit++) if((mask&(1<<bit))!=0) weights[bit/3][bit%3]=1+bit%4;
            match(weights);
        }
        System.out.printf("514 matching oracles passed %.1f ms%n",(System.nanoTime()-timer)/1e6);
        try(var paths=Files.walk(Path.of("junction-walk"))) {
            System.out.println("NOFOLLOW walk: "+paths.map(Path::toString).toList());
        }
        desktop();
    }
}