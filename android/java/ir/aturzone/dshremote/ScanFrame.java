package ir.aturzone.dshremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Dims the camera preview around a rounded square and marks the corners of the square. */
public final class ScanFrame extends View {
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outside = new Path();
    private final Path corners = new Path();
    private final RectF square = new RectF();
    private final float density = getResources().getDisplayMetrics().density;

    public ScanFrame(Context context, AttributeSet attributes) {
        super(context, attributes);
        shade.setColor(context.getColor(R.color.scan_shade));
        corner.setColor(context.getColor(R.color.text_primary));
        corner.setStyle(Paint.Style.STROKE);
        corner.setStrokeCap(Paint.Cap.ROUND);
        corner.setStrokeWidth(3 * density);
    }

    /** Color of the corners: white while searching, red for a wrong code, green for an accepted one. */
    void setCornerColor(int color) {
        corner.setColor(color);
        invalidate();
    }

    /** Place the square, in the coordinates of this view. */
    void setSquare(float left, float top, float side) {
        square.set(left, top, left + side, top + side);
        rebuild();
        invalidate();
    }

    private void rebuild() {
        float radius = 28 * density;
        outside.reset();
        outside.setFillType(Path.FillType.EVEN_ODD);
        outside.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
        outside.addRoundRect(square, radius, radius, Path.Direction.CW);

        corners.reset();
        float arm = 22 * density;
        for (int i = 0; i < 4; i++) {
            boolean right = i == 1 || i == 2;
            boolean bottom = i >= 2;
            float x = right ? square.right : square.left;
            float y = bottom ? square.bottom : square.top;
            float dx = right ? -1 : 1;
            float dy = bottom ? -1 : 1;
            corners.moveTo(x, y + dy * (radius + arm));
            corners.lineTo(x, y + dy * radius);
            corners.quadTo(x, y, x + dx * radius, y);
            corners.lineTo(x + dx * (radius + arm), y);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (square.isEmpty()) return;
        canvas.drawPath(outside, shade);
        canvas.drawPath(corners, corner);
    }
}
