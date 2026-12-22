package com.classiceditor.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Vertical opacity control matching the editor reference panel. */
public class OpacityPanel extends View {
  public interface Host { float opacity(); void apply(float value); void close(); }
  private final Host host;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private boolean dragging = false;
  public OpacityPanel(Context context, Host host) { super(context); this.host=host; }
  private boolean in(float x,float y,float l,float t,float r,float b) {
    float fx=x/getWidth(), fy=y/getHeight(); return fx>=l&&fx<=r&&fy>=t&&fy<=b;
  }
  private float valueFromY(float y) {
    float t=(0.94f-y/getHeight())/0.78f; return Math.max(0f,Math.min(1f,t));
  }
  private void update(float y) { host.apply(valueFromY(y)); invalidate(); }
  @Override protected void onDraw(Canvas c) {
    float w=getWidth(),h=getHeight(),v=Math.max(0f,Math.min(1f,host.opacity()));
    p.setStyle(Paint.Style.FILL); p.setColor(0xFF303030);
    c.drawRoundRect(new RectF(0,0,w,h),w*.025f,w*.025f,p);
    p.setColor(0xFF176A79); c.drawCircle(w*.14f,h*.09f,w*.067f,p);
    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w*.018f); p.setColor(0xFFE7FFFF);
    c.drawArc(new RectF(w*.085f,h*.035f,w*.195f,h*.145f),-55,300,false,p);
    p.setStyle(Paint.Style.FILL);
    float cx=w*.66f,top=h*.15f,bottom=h*.94f,knob=bottom-v*(bottom-top);
    p.setStrokeWidth(w*.012f); p.setColor(0xFFDDDDDD); c.drawLine(cx,top,cx,bottom,p);
    p.setStrokeWidth(w*.024f); p.setColor(0xFF16A895); c.drawLine(cx,bottom,cx,knob,p);
    c.drawCircle(cx,knob,w*.072f,p);
    p.setColor(0xFFBDBDBD); c.drawRect(w*.07f,h*.86f,w*.40f,h*.96f,p);
    p.setColor(0xFF111111); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(h*.075f);
    c.drawText(Math.round(v*100f)+" %",w*.235f,h*.935f,p);
    p.setColor(0xFFBDBDBD); c.drawRect(w*.86f,h*.03f,w*.96f,h*.13f,p);
    p.setColor(0xFFFFFFFF); p.setStrokeWidth(w*.018f);
    c.drawLine(w*.88f,h*.05f,w*.94f,h*.11f,p); c.drawLine(w*.94f,h*.05f,w*.88f,h*.11f,p);
  }
  @Override public boolean onTouchEvent(MotionEvent e) {
    float x=e.getX(),y=e.getY();
    switch(e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        if(in(x,y,.84f,.02f,.98f,.15f)){host.close();return true;}
        if(in(x,y,.06f,.02f,.23f,.17f)){host.apply(1f);invalidate();return true;}
        if(in(x,y,.48f,.12f,.84f,.97f)){dragging=true;update(y);return true;}
        return true;
      case MotionEvent.ACTION_MOVE: if(dragging) update(y); return true;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL: dragging=false; return true;
    }
    return true;
  }
}
