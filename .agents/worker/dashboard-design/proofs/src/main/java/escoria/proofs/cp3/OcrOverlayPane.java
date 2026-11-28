package escoria.proofs.cp3;

import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;

import java.util.ArrayList;
import java.util.List;

public final class OcrOverlayPane extends StackPane {

    public record PixelBox(String label, double x, double y, double width, double height, Color stroke) {
    }

    public record ViewportRect(double x, double y, double width, double height) {
    }

    public record ViewportTransform(double offsetX, double offsetY, double renderedWidth, double renderedHeight, double scale) {
        public ViewportRect imageToViewport(PixelBox box) {
            return new ViewportRect(
                    offsetX + box.x() * scale,
                    offsetY + box.y() * scale,
                    box.width() * scale,
                    box.height() * scale
            );
        }

        public ViewportRect viewportToImage(ViewportRect vp) {
            return new ViewportRect(
                    (vp.x() - offsetX) / scale,
                    (vp.y() - offsetY) / scale,
                    vp.width() / scale,
                    vp.height() / scale
            );
        }
    }

    private final ImageView imageView = new ImageView();
    private final Canvas overlayCanvas = new Canvas();
    private final List<PixelBox> boxes = new ArrayList<>();

    public OcrOverlayPane() {
        setMinSize(0, 0);
        setAlignment(Pos.CENTER);

        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        imageView.fitWidthProperty().bind(widthProperty());
        imageView.fitHeightProperty().bind(heightProperty());

        overlayCanvas.setMouseTransparent(true);
        overlayCanvas.widthProperty().bind(widthProperty());
        overlayCanvas.heightProperty().bind(heightProperty());

        getChildren().addAll(imageView, overlayCanvas);

        widthProperty().addListener((o, a, b) -> redraw());
        heightProperty().addListener((o, a, b) -> redraw());
        imageView.boundsInParentProperty().addListener((o, a, b) -> redraw());
    }

    public void setImageAndBoxes(Image image, List<PixelBox> ocrBoxes) {
        imageView.setImage(image);
        boxes.clear();
        if (ocrBoxes != null) {
            boxes.addAll(ocrBoxes);
        }
        redraw();
    }

    public ImageView getImageView() { return imageView; }
    public Canvas getOverlayCanvas() { return overlayCanvas; }
    public Bounds getImageBoundsInParent() { return imageView.getBoundsInParent(); }

    public ViewportTransform computeViewportTransform() {
        Image img = imageView.getImage();
        double cw = getWidth();
        double ch = getHeight();
        if (img == null || cw <= 0 || ch <= 0 || img.getWidth() <= 0 || img.getHeight() <= 0) {
            return new ViewportTransform(0, 0, 0, 0, 1.0);
        }
        double iw = img.getWidth();
        double ih = img.getHeight();
        Bounds ivBounds = imageView.getBoundsInParent();
        if (ivBounds.getWidth() > 0 && ivBounds.getHeight() > 0) {
            double scale = ivBounds.getWidth() / iw;
            return new ViewportTransform(
                    ivBounds.getMinX(),
                    ivBounds.getMinY(),
                    ivBounds.getWidth(),
                    ivBounds.getHeight(),
                    scale
            );
        }
        double scale = Math.min(cw / iw, ch / ih);
        double renderedW = iw * scale;
        double renderedH = ih * scale;
        double offsetX = (cw - renderedW) / 2.0;
        double offsetY = (ch - renderedH) / 2.0;
        return new ViewportTransform(offsetX, offsetY, renderedW, renderedH, scale);
    }

    public void redraw() {
        double w = overlayCanvas.getWidth();
        double h = overlayCanvas.getHeight();
        GraphicsContext gc = overlayCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        if (imageView.getImage() == null || w <= 0 || h <= 0) {
            return;
        }
        ViewportTransform tx = computeViewportTransform();
        for (PixelBox b : boxes) {
            ViewportRect r = tx.imageToViewport(b);
            gc.setStroke(b.stroke());
            gc.setLineWidth(2.0);
            gc.strokeRect(r.x(), r.y(), r.width(), r.height());
            gc.setFill(b.stroke());
            gc.fillText(b.label(), r.x() + 4, Math.max(12, r.y() - 4));
        }
    }

    public static WritableImage createSyntheticOcrImage(int width, int height, List<PixelBox> boxes) {
        WritableImage img = new WritableImage(width, height);
        PixelWriter pw = img.getPixelWriter();
        Color bg = Color.web("#f4f6f9");
        Color grid = Color.web("#dde3ea");
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean onGrid = (x % 50 == 0) || (y % 50 == 0);
                pw.setColor(x, y, onGrid ? grid : bg);
            }
        }
        for (PixelBox b : boxes) {
            int x0 = (int) Math.max(0, Math.round(b.x()));
            int y0 = (int) Math.max(0, Math.round(b.y()));
            int x1 = (int) Math.min(width, Math.round(b.x() + b.width()));
            int y1 = (int) Math.min(height, Math.round(b.y() + b.height()));
            Color fill = b.stroke().deriveColor(0, 1, 1, 0.25);
            for (int y = y0; y < y1; y++) {
                for (int x = x0; x < x1; x++) {
                    pw.setColor(x, y, fill);
                }
            }
        }
        return img;
    }
}
