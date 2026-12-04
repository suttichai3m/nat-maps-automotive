package app.morphe.extension.mapsautomotive.patches;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Draws a native-guidance glyph using a 24-unit vector and no bitmap allocation. */
final class NatNavigationArrow extends Drawable {
    private final Path path=new Path();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean left;

    NatNavigationArrow(NatNativeGuidance.Maneuver turn,boolean dark,boolean bold) {
        NatManeuverType type=turn==null?NatManeuverType.UNKNOWN:turn.type;
        String side=turn==null?"":turn.side;
        left=type.name().endsWith("_LEFT")||"SIDE_LEFT".equals(side)
                &&(type==NatManeuverType.U_TURN||type==NatManeuverType.HIGHWAY_EXIT||type==NatManeuverType.MERGE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(type==NatManeuverType.UNKNOWN?NatCockpitStyle.secondary(dark):NatCockpitStyle.accent(dark));
        paint.setStrokeWidth(bold?2.9f:2.2f);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        boolean directional="SIDE_LEFT".equals(side)||"SIDE_RIGHT".equals(side);
        switch(type) {
            case STRAIGHT:
                line(12,21,12,4,7,9);line(12,4,17,9);break;
            case TURN_LEFT: case TURN_RIGHT:
                path.moveTo(7,21);path.lineTo(7,11);path.quadTo(7,7,12,7);
                path.lineTo(21,7);line(16,2,21,7,16,12);break;
            case SLIGHT_LEFT: case SLIGHT_RIGHT:
                path.moveTo(7,21);path.lineTo(7,16);path.quadTo(7,13,11,10);
                path.lineTo(20,4);line(13,3,20,4,19,11);break;
            case SHARP_LEFT: case SHARP_RIGHT:
                path.moveTo(6,21);path.lineTo(6,7);path.quadTo(6,4,10,6);
                path.lineTo(21,16);line(20,9,21,16,14,16);break;
            case KEEP_LEFT: case KEEP_RIGHT:
                path.moveTo(9,21);path.cubicTo(9,11,17,12,17,4);line(12,8,17,4,21,9);
                line(9,14,5,8,5,4);break;
            case HIGHWAY_EXIT:
                if (!directional) { line(4,20,4,5,20,5,20,20,4,20);line(8,16,15,9); }
                else { line(12,21,12,4);line(12,14,21,7,16,7);line(21,7,21,12); }
                break;
            case MERGE:
                line(12,21,12,4,7,9);line(12,4,17,9);
                if (directional) line(20,21,20,17,12,12);
                break;
            case U_TURN:
                if (!directional) { unknown(); break; }
                path.moveTo(5,20);path.lineTo(5,10);path.cubicTo(5,1,18,1,18,10);
                path.lineTo(18,18);line(14,14,18,18,22,14);break;
            case ROUNDABOUT: case ROUNDABOUT_EXIT:
                // A neutral ring identifies a roundabout without assuming circulation or exit angle.
                path.addCircle(12,10,6,Path.Direction.CW);line(12,17,12,21);break;
            case DESTINATION:
                path.moveTo(5,21);path.lineTo(5,5);path.quadTo(11,1,15,5);
                path.quadTo(17,6,20,4);path.lineTo(20,13);path.quadTo(16,15,12,12);
                path.quadTo(9,10,5,13);break;
            default: unknown();
        }
    }

    private void unknown() { line(7,12,17,12); }

    private void line(float... points) {
        path.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2) path.lineTo(points[i],points[i+1]);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds=getBounds();int save=canvas.save();
        canvas.translate(bounds.left,bounds.top);canvas.scale(bounds.width()/24f,bounds.height()/24f);
        if(left){canvas.translate(24,0);canvas.scale(-1,1);}
        canvas.drawPath(path,paint);canvas.restoreToCount(save);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha);invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter);invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
