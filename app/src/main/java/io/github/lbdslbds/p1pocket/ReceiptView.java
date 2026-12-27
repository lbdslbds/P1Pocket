package io.github.lbdslbds.p1pocket;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewTreeObserver;

/** Draw at paper aspect ratio without allocating a screen-sized bitmap. */
final class ReceiptView extends View implements ViewTreeObserver.OnScrollChangedListener {
    private final Ui ui;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF paper = new RectF();
    private final Path edge = new Path();
    private final Drawable cat;
    private final Rect visible = new Rect();
    private final PreviewBands bands = new PreviewBands();
    private Raster preview;
    private String hint = "";

    public ReceiptView(android.content.Context context) {
        super(context);
        ui = new Ui(context);
        cat = ui.context.getDrawable(R.drawable.sleep);
        setBackground(ui.round(ui.color(R.color.mat), 22));
        setClipToOutline(true);
    }

    void show(Raster bitmap, String label) {
        preview = bitmap;
        bands.clear();
        hint = label;
        setContentDescription(bitmap == null ? label : "黑白打印预览，宽 384 点，高 " + bitmap.height + " 点");
        requestLayout();
        invalidate();
    }

    void trim() {
        bands.clear();
        invalidate();
    }

    int cachedBytes() { return bands.bytes(); }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnScrollChangedListener(this);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnScrollChangedListener(this);
        bands.clear();
        super.onDetachedFromWindow();
    }

    @Override public void onScrollChanged() {
        if (preview != null) invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        float pw = Math.max(1, Math.min(ui.dp(368), w - ui.dp(64)));
        float h = preview == null ? ui.dp(138) : pw * preview.height / Raster.WIDTH;
        float top = ui.dp(20);
        paper.set((w - pw) / 2, top, (w + pw) / 2, top + h);
        setMeasuredDimension(w, Math.round(paper.bottom) + ui.dp(29));
        edge.reset();
        edge.moveTo(paper.left, paper.top);
        edge.lineTo(paper.left, paper.bottom);
        int teeth = Math.max(1, Math.round(pw / ui.dp(10)));
        for (int i = 0; i < teeth; i++) {
            edge.lineTo(paper.left + (i + .5f) * pw / teeth, paper.bottom + ui.dp(4));
            edge.lineTo(paper.left + (i + 1) * pw / teeth, paper.bottom);
        }
        edge.lineTo(paper.right, paper.top);
        edge.close();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!getLocalVisibleRect(visible)) {
            bands.clear();
            return;
        }
        paint.setColor(ui.color(R.color.dot));
        int gap = ui.dp(14);
        for (int x = gap / 2; x < getWidth(); x += gap) {
            for (int y = Math.max(0, visible.top / gap - 1) * gap + gap / 2;
                 y < getHeight() && y <= visible.bottom + gap; y += gap) {
                if (!paper.contains(x, y)) canvas.drawCircle(x, y, ui.dp(.8f), paint);
            }
        }
        paint.setColor(ui.color(R.color.slot));
        int radius = ui.dp(4);
        canvas.drawRoundRect(paper.left - ui.dp(10), paper.top - radius, paper.right + ui.dp(10),
                paper.top + radius, radius, radius, paint);
        canvas.save();
        canvas.translate(0, ui.dp(3));
        paint.setColor(0x170F0832);
        canvas.drawPath(edge, paint);
        canvas.restore();
        paint.setColor(Color.WHITE);
        canvas.drawPath(edge, paint);
        if (preview != null) {
            paint.setColor(Color.BLACK);
            bands.draw(preview, visible, paper, canvas, paint);
        } else {
            int x = getWidth() / 2, y = (int) paper.top + ui.dp(14);
            cat.setBounds(x - ui.dp(69), y, x + ui.dp(69), y + ui.dp(66));
            cat.draw(canvas);
            paint.setColor(ui.color(R.color.paper_hint));
            paint.setTextSize(ui.dp(14));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(hint, x, paper.top + ui.dp(106), paint);
        }
    }
}
