package ir.aturzone.openhub.surface;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Measures texts for Blood and draws its display lists, with the same paint for both. It uses no GPU. */
final class WidgetPainter implements Router.Worker {
    private static final String FONTS = "fonts/";
    /** Holds only fonts that exist, so it has no limit of its own. */
    private static final Map<String, Typeface> FACES = new ConcurrentHashMap<>();

    private final AssetManager assets;
    /** Pixels in one 64th of a dp. */
    private final float unit;

    WidgetPainter(AssetManager assets, float density) {
        this.assets = assets;
        unit = density / WidgetCodec.UNIT;
    }

    /** Answers at once, on the calling thread. */
    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.WIDGET_MEASURE) return false;
        try {
            List<WidgetCodec.Measured> all = new ArrayList<>();
            for (WidgetCodec.Ask ask : WidgetCodec.asks(message.payload)) all.add(measure(ask));
            request.done(WidgetCodec.measured(all));
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
        } catch (IllegalStateException e) {
            request.fail(Failures.MISSING);
        } catch (RuntimeException e) {
            request.fail(Failures.INTERNAL);
        }
        return true;
    }

    private WidgetCodec.Measured measure(WidgetCodec.Ask ask) {
        Paint paint = text(ask.font, ask.size);
        long room = ask.room == WidgetCodec.ANY_ROOM ? Long.MAX_VALUE : ask.room;
        Fit fit = Fit.of(ask.text, ask.tail, room, each -> units(paint.measureText(each)));
        Paint.FontMetrics metrics = paint.getFontMetrics();
        return new WidgetCodec.Measured(fit.width, fit.kept, units(-metrics.ascent), units(metrics.descent));
    }

    private long units(float pixels) {
        return Math.max(0, (long) Math.ceil(pixels / unit));
    }

    /** Pixels of the picture at full size. */
    long pixels(DisplayList list) {
        return (long) side(list.width, 1) * side(list.height, 1);
    }

    int pixels(int units) {
        return Math.round(units * unit);
    }

    /** {@code scale} is 1, or less for a picture that would be too large. */
    Bitmap draw(DisplayList list, double scale) {
        Bitmap bitmap = Bitmap.createBitmap(side(list.width, scale), side(list.height, scale), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        // Whole pixels are a little more than the picture needs. It fills them, so that no edge stays empty.
        canvas.scale(bitmap.getWidth() / (list.width * unit), bitmap.getHeight() / (list.height * unit));
        for (DisplayList.Op op : list.ops) {
            if (op.text != null) {
                Paint paint = text(op.font, op.size);
                paint.setColor(op.argb);
                canvas.drawText(op.text, op.x * unit, op.baseline * unit, paint);
            } else {
                canvas.drawPath(path(op.shape), shape(op));
            }
        }
        return bitmap;
    }

    private int side(int units, double scale) {
        return Math.max(1, (int) Math.ceil(units * (double) unit * scale));
    }

    private Paint shape(DisplayList.Op op) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(op.argb);
        if (op.stroke > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(op.stroke * unit);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }
        return paint;
    }

    private Path path(DisplayList.Shape shape) {
        Path path = new Path();
        path.setFillType(Path.FillType.EVEN_ODD);
        float[] at = new float[shape.points.length];
        for (int i = 0; i < at.length; i++) at[i] = shape.points[i] * unit;
        int i = 0;
        for (byte verb : shape.verbs) {
            switch (verb) {
                case DisplayList.MOVE:
                    path.moveTo(at[i], at[i + 1]);
                    i += 2;
                    break;
                case DisplayList.LINE:
                    path.lineTo(at[i], at[i + 1]);
                    i += 2;
                    break;
                case DisplayList.CUBIC:
                    path.cubicTo(at[i], at[i + 1], at[i + 2], at[i + 3], at[i + 4], at[i + 5]);
                    i += 6;
                    break;
                default:
                    path.close();
            }
        }
        return path;
    }

    /** The only place that makes a paint for text. Without hinting a text is equally wide at every scale. */
    private Paint text(String font, int size) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
        paint.setHinting(Paint.HINTING_OFF);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(face(font));
        paint.setTextSize(size * unit);
        return paint;
    }

    /** Another face in place of a missing one would make every measure wrong, so there is none. */
    private Typeface face(String font) {
        if (font.isEmpty()) return Typeface.MONOSPACE;
        if (!font.startsWith(FONTS) || font.contains("..")) throw new IllegalArgumentException("font");
        Typeface face = FACES.get(font);
        if (face == null) {
            // Typeface.createFromAsset would give the default face for a file that it cannot read.
            face = new Typeface.Builder(assets, font).build();
            if (face == null) throw new IllegalStateException("font");
            FACES.put(font, face);
        }
        return face;
    }
}
