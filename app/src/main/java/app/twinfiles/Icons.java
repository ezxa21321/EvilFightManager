package app.twinfiles;

import android.graphics.*;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.widget.ImageView;

/** Outlined icons on a 24×24 grid. */
final class Icons {
    static final String SEARCH = "M10,4a6,6 0,1 0,0.01 0zM14.5,14.5L20,20";
    static final String GEAR = "M12,9a3,3 0,1 0,0.01 0zM10.5,3h3l.5,2.5 1.7,1 2.4,-.8 1.5,2.6 -1.9,1.7v2l1.9,1.7 -1.5,2.6 -2.4,-.8 -1.7,1 -.5,2.5h-3l-.5,-2.5 -1.7,-1 -2.4,.8 -1.5,-2.6 1.9,-1.7v-2L4.4,8.3 5.9,5.7l2.4,.8 1.7,-1z";
    static final String EXPORT = "M14,3H6v18h5M14,3l4,4v5M14,3v4h4M17,13v6M14.5,16.5L17,19l2.5,-2.5M14,21h6";
    static final String PAUSE = "M9,5v14M15,5v14";
    static final String PLAY = "M8,5l11,7 -11,7z";
    static final String CPU = "M4,4h16v16H4zM7,7h4v5H7zM13,7h4v2h-4zM13,11h4v6h-4zM7,14h4v3H7z";
    static final String MEMORY = "M6,6h12v12H6zM10,10h4v4h-4zM9,2v4M15,2v4M9,18v4M15,18v4M2,9h4M2,15h4M18,9h4M18,15h4";
    static final String STORAGE = "M5,6h14l2,6v6H3v-6zM3,12h18M16,15h2";
    static final String BATTERY = "M10,2h4v2h3v18H7V4h3z";
    static final String TEMPERATURE = "M10,14V5a2,2 0,0 1,4 0v9a4,4 0,1 1,-4 0zM12,10v7";
    static final String WIFI = "M3,9q9,-8 18,0M6,13q6,-5.5 12,0M9,16.5q3,-2.5 6,0M12,19.5v.2";
    static final String CUBE = "M12,3l8,4.5v9L12,21l-8,-4.5v-9zM4,7.5l8,4.5 8,-4.5M12,12v9";
    static final String PHONE = "M7,3h10v18H7zM13.5,6.5h.1";
    static final String SORT = "M12,3l-3,3h6zM12,21l-3,-3h6zM5,15l2.5,-6 2.5,6M6,13h3M14,9h5l-5,6h5";
    static final String DOWN = "M6,9l6,6 6,-6";
    static final String UP = "M6,15l6,-6 6,6";
    static final String WIDGETS = "M4,4h6v6H4zM4,14h6v6H4zM14,14h6v6h-6zM17,2.5l4.5,4.5 -4.5,4.5 -4.5,-4.5z";
    static final String CHART = "M5,20v-6M10,20v-9M15,20v-5M20,20v-10M4,10l6,-5 5,4 5,-6";
    static final String HISTORY = "M4,12a8,8 0,1 0,2.5 -5.8L4,8.5M4,4v4.5h4.5M12,8v4l3,2";
    static final String ROCKET = "M14,4q4,-2 6,0q2,2 0,6l-6,6 -6,-6zM9,9H5l-2,4h4M15,15v4l-4,2v-4M6,16l-2,4 4,-2M15,8h.1";

    static ShapeDrawable of(String data, int color, int size) {
        Path path = androidx.core.graphics.PathParser.createPathFromPathData(data);
        ShapeDrawable d = new ShapeDrawable(new PathShape(path, 24, 24));
        Paint paint = d.getPaint();
        paint.setColor(color);
        boolean solid = data.equals(BATTERY);
        paint.setStyle(solid ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        d.setIntrinsicWidth(size);
        d.setIntrinsicHeight(size);
        return d;
    }

    static ImageView view(MainActivity a, String data, int color, int size, int box) {
        ImageView v = new ImageView(a);
        v.setImageDrawable(of(data, color, a.dp(size)));
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setMinimumWidth(a.dp(box));
        v.setMinimumHeight(a.dp(box));
        return v;
    }
}
