package dev.rnaml.demo;

import android.graphics.*;
import android.view.View;
import dev.rnaml.ui.Palette;

/** 用统一坐标绘制目录缩略图，避免列表里的预览抢走点击。 */
final class Preview extends View {
    private final Palette p;
    private final int id;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    Preview(Palette theme, int id) {
        super(theme.context);
        this.id = id;
        p = theme;
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setTypeface(Typeface.DEFAULT_BOLD);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void rect(Canvas c,int color,float x,float y,float w,float h,float r) {
        pen.setColor(color);
        c.drawRoundRect(x,y,x+w,y+h,r,r,pen);
    }
    private void line(Canvas c,int color,float x,float y,float u,float v) {
        pen.setColor(color);
        pen.setStrokeWidth(2);
        c.drawLine(x,y,u,v,pen);
    }
    private void dot(Canvas c,int color,float x,float y,float r) {
        pen.setColor(color);
        c.drawCircle(x,y,r,pen);
    }
    private void text(Canvas c,int color,String value,int sp,float x,float y) {
        pen.setColor(color);
        pen.setTextSize(sp);
        c.drawText(value,x,y,pen);
    }
    @Override protected void onDraw(Canvas c) {
        float s = id < 0 ? getResources().getDisplayMetrics().density : Math.min(getWidth(),getHeight())/126f;
        c.translate(getWidth()/2f,getHeight()/2f);
        c.scale(s,s);
        int a=p.primary, b=p.selected, ink=p.ink, white=p.onPrimary, bg=p.surface;
        if (id == -1) {
            line(c,white,-8,0,9,0); line(c,white,-8,0,-1,-7); line(c,white,-8,0,-1,7);
        } else if (id == -2) {
            dot(c,white,0,0,10); dot(c,a,5,6,5);
            dot(c,a,-6,0,1.5f); dot(c,a,-3,-5,1.5f); dot(c,a,3,-5,1.5f); dot(c,a,6,0,1.5f);
        } else if (id == -3) {
            for(int y=-6;y<=6;y+=6) dot(c,white,0,y,1.8f);
        } else if (id == -4) {
            line(c,p.muted,-2,-5,3,0); line(c,p.muted,3,0,-2,5);
        } else {
            rect(c,p.container,-49,-49,98,98,16);
            switch (Catalog.Item.values()[id]) {
                case BUTTON:
                    rect(c,a,-35,-14,70,28,14); text(c,white,"按钮",12,0,4); break;
                case FAB:
                    rect(c,b,-24,-24,48,48,15); line(c,a,-9,0,9,0); line(c,a,0,-9,0,9); break;
                case CARD:
                    rect(c,b,-35,-30,70,60,9); rect(c,bg,-35,3,70,27,8);
                    dot(c,a,17,-14,7); rect(c,ink,-28,11,33,4,2); rect(c,p.outline,-28,20,48,3,2); break;
                case CHECK:
                    rect(c,p.outline,-29,-10,20,20,4); rect(c,p.container,-27,-8,16,16,2);
                    rect(c,a,9,-10,20,20,4); line(c,white,13,0,17,4); line(c,white,17,4,25,-5); break;
                case SWITCH:
                    rect(c,a,-26,-15,52,30,15); dot(c,white,11,0,11); break;
                case RADIO:
                    for (int x : new int[]{-19,19}) { dot(c,x<0?p.outline:a,x,0,11); dot(c,p.container,x,0,8.5f); }
                    dot(c,a,19,0,5.5f); break;
                case SLIDER:
                    rect(c,b,-38,-3,76,6,3); rect(c,a,-38,-3,48,6,3); rect(c,a,7,-14,6,28,3); break;
                case PROGRESS:
                    pen.setStyle(Paint.Style.STROKE); pen.setStrokeWidth(5); pen.setColor(b); c.drawCircle(0,0,21,pen);
                    pen.setColor(a); c.drawArc(-21,-21,21,21,-90,232,false,pen); pen.setStyle(Paint.Style.FILL); break;
                case FIELD:
                    rect(c,a,-39,-17,78,34,6); rect(c,bg,-37,-15,74,30,4);
                    text(c,ink,"Aa",14,-23,5); line(c,a,-12,-7,-12,7); break;
                case DIALOG:
                    rect(c,bg,-36,-30,72,60,12); rect(c,ink,-26,-19,30,5,2); rect(c,p.outline,-26,-7,50,3,2);
                    rect(c,p.outline,-26,0,42,3,2); rect(c,a,5,12,21,8,4); break;
                case CHIP:
                    rect(c,b,-39,-12,36,24,8); rect(c,bg,3,-12,36,24,8);
                    line(c,a,-27,0,-23,4); line(c,a,-23,4,-15,-4); line(c,p.outline,14,0,28,0); break;
                case TABS:
                    rect(c,bg,-42,-16,84,32,5); rect(c,a,-34,-2,25,4,2); rect(c,p.outline,9,-2,25,4,2);
                    rect(c,a,-35,13,27,3,2); break;
                case LIST: case MENU:
                    if(id==Catalog.Item.MENU.ordinal()) rect(c,bg,-36,-32,72,64,8);
                    for(int y=-18;y<=18;y+=18) { dot(c,a,-22,y,5); rect(c,p.muted,-10,y-2,y==0?26:36,4,2); } break;
                case SNACK:
                    rect(c,ink,-42,-14,84,28,6); rect(c,bg,-34,-2,34,4,2); text(c,bg,"撤销",9,23,3); break;
                case TYPE: text(c,a,"Aa",38,0,12); break;
            }
        }
    }
}
