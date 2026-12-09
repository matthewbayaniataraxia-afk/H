package com.poolcoach.overlay;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.nio.ByteBuffer;
import java.util.*;

public class OverlayService extends Service {
    private WindowManager wm;
    private WindowManager.LayoutParams gp,bp;
    private Guide guide; private LinearLayout bar; private TextView status, groupButton, showButton;
    private MediaProjection projection; private VirtualDisplay display; private volatile ImageReader reader; private HandlerThread worker;
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile RectF table; private volatile PointF manualCue; private volatile int group=0; private volatile boolean visible=true;
    private volatile float sizeFactor=1f; private int edit=0; private PointF first; private volatile int width,height; private volatile boolean closing=false;
    private volatile Result result; private long lastFrame=0; private long lastUi=0;
    private static final String[] GROUPS={"ANY","SOLID","STRIPE","8"};
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||"STOP".equals(i.getAction())||!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        if(projection!=null)return START_NOT_STICKY;
        Intent data=i.getParcelableExtra("capture");if(data==null){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("coach2","Pool Coach",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,0,new Intent(this,OverlayService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(this,"coach2").setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("Pool Coach 2.0").setContentText("Local screen analysis active • Stop to end capture").setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
        if(Build.VERSION.SDK_INT>=29)startForeground(7,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);else startForeground(7,n);
        try{
            wm=getSystemService(WindowManager.class);DisplayMetrics dm=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);width=dm.widthPixels;height=dm.heightPixels;
            
            createWindows();
            worker=new HandlerThread("local-pool-vision");worker.start();Handler h=new Handler(worker.getLooper());
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("result",Activity.RESULT_CANCELED),data);
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){main.post(()->stopSelf());}@Override public void onCapturedContentResize(int w,int h){main.post(()->{if(!closing)resizeCapture();});}},main);
            reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
            reader.setOnImageAvailableListener(this::readFrame,h);
            display=projection.createVirtualDisplay("PoolCoachLocal",width,height,dm.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,h);
        }catch(Exception ex){Toast.makeText(this,"Start failed: "+ex.getMessage(),Toast.LENGTH_LONG).show();stopSelf();}
        return START_NOT_STICKY;
    }
    private WindowManager.LayoutParams params(int w,int h,int flags){WindowManager.LayoutParams p=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.LEFT;if(Build.VERSION.SDK_INT>=28)p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;return p;}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void createWindows(){
        guide=new Guide();gp=params(-1,-1,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);gp.alpha=.65f;wm.addView(guide,gp);
        bar=new LinearLayout(this);bar.setOrientation(1);bar.setPadding(dp(3),dp(2),dp(3),dp(3));bar.setBackground(bg(0xf0182730,8));
        status=new TextView(this);status.setTextColor(0xffd6f9ee);status.setTextSize(12);status.setPadding(dp(6),dp(5),dp(6),dp(5));status.setText("POOL COACH • TABLE to calibrate • drag here");bar.addView(status);
        LinearLayout row=new LinearLayout(this);bar.addView(row);
        button(row,"TABLE",()->{edit=1;first=null;table=null;manualCue=null;result=null;touchMode(true);status.setText("Tap top-left inside cushion");});
        groupButton=button(row,"ANY",()->{group=(group+1)%4;groupButton.setText(GROUPS[group]);result=null;guide.invalidate();});
        button(row,"CUE",()->{if(table!=null){edit=3;touchMode(true);status.setText("Tap cue ball center to correct detection");}});
        button(row,"−",()->{sizeFactor=Math.max(.65f,sizeFactor-.1f);result=null;});
        button(row,"+",()->{sizeFactor=Math.min(1.5f,sizeFactor+.1f);result=null;});
        showButton=button(row,"HIDE",()->{visible=!visible;showButton.setText(visible?"HIDE":"SHOW");guide.invalidate();});
        button(row,"×",()->stopSelf());
        bp=params(-2,-2,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);bp.x=dp(5);bp.y=dp(5);
        status.setOnTouchListener(new View.OnTouchListener(){float x,y;int ox,oy;public boolean onTouch(View v,MotionEvent e){switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();ox=bp.x;oy=bp.y;return true;case MotionEvent.ACTION_MOVE:bp.x=Math.max(0,Math.min(width-bar.getWidth(),ox+Math.round(e.getRawX()-x)));bp.y=Math.max(0,Math.min(height-bar.getHeight(),oy+Math.round(e.getRawY()-y)));wm.updateViewLayout(bar,bp);return true;default:return true;}}});wm.addView(bar,bp);
    }
    private TextView button(LinearLayout row,String label,Runnable r){TextView b=new TextView(this);b.setText(label);b.setTextColor(Color.WHITE);b.setTextSize(12);b.setGravity(Gravity.CENTER);b.setPadding(dp(7),dp(7),dp(7),dp(7));b.setBackground(bg(0xff344e5e,5));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.setMargins(dp(1),0,dp(1),0);row.addView(b,p);b.setOnClickListener(v->r.run());return b;}
    private void touchMode(boolean touch){gp.flags=WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|(touch?0:WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);wm.updateViewLayout(guide,gp);guide.invalidate();}
    private void resizeCapture(){
        if(closing||display==null||worker==null)return;
        DisplayMetrics dm=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);
        if(dm.widthPixels==width&&dm.heightPixels==height)return;
        try{width=dm.widthPixels;height=dm.heightPixels;table=null;manualCue=null;result=null;edit=0;first=null;touchMode(false);
            ImageReader old=reader;reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);reader.setOnImageAvailableListener(this::readFrame,new Handler(worker.getLooper()));
            display.resize(width,height,dm.densityDpi);display.setSurface(reader.getSurface());if(old!=null){old.setOnImageAvailableListener(null,null);old.close();}
            bp.x=dp(5);bp.y=dp(5);wm.updateViewLayout(bar,bp);status.setText(width>height?"TABLE • calibrate landscape table":"Open landscape practice table");guide.invalidate();
        }catch(Exception ex){stopSelf();}
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);main.post(()->resizeCapture());}
    @Override public void onDestroy(){closing=true;try{if(display!=null)display.release();}catch(Exception ignored){}try{if(reader!=null){reader.setOnImageAvailableListener(null,null);reader.close();}}catch(Exception ignored){}try{if(projection!=null)projection.stop();}catch(Exception ignored){}if(worker!=null)worker.quitSafely();if(wm!=null){if(bar!=null&&bar.isAttachedToWindow())wm.removeView(bar);if(guide!=null&&guide.isAttachedToWindow())wm.removeView(guide);}stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    private void readFrame(ImageReader source){
        try(Image im=source.acquireLatestImage()){
            if(im==null||closing||width<height)return;long now=SystemClock.elapsedRealtime();RectF t=table;if(t==null||now-lastFrame<180||!visible)return;lastFrame=now;
            Image.Plane plane=im.getPlanes()[0];
            Frame f=new Frame(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),im.getWidth(),im.getHeight());
            Result next=analyze(f,t,group,sizeFactor,manualCue);if(table!=t||closing||source!=reader)return;result=next;
            if(next.cue!=null&&manualCue!=null)manualCue=next.cue.p;
            main.post(()->{if(closing||guide==null)return;guide.invalidate();if(edit==0&&SystemClock.elapsedRealtime()-lastUi>650){lastUi=SystemClock.elapsedRealtime();Result rr=result;if(rr!=null)status.setText(rr.cue==null?"Cue not found • CUE to mark":rr.shot==null?"Balls: "+rr.balls.size()+" • no clear shot":"AUTO • "+rr.balls.size()+" balls • "+(rr.shot.bank==null?"direct":"bank")+" • "+GROUPS[group]);}});
        }catch(Exception ignored){}
    }
    static class Frame{final ByteBuffer b;final int row,pixel,w,h;Frame(ByteBuffer b,int row,int pixel,int w,int h){this.b=b;this.row=row;this.pixel=pixel;this.w=w;this.h=h;}int rgb(float x,float y){int ix=Math.max(0,Math.min(w-1,Math.round(x))),iy=Math.max(0,Math.min(h-1,Math.round(y)));int z=iy*row+ix*pixel;if(z+2>=b.limit())return 0;return ((b.get(z)&255)<<16)|((b.get(z+1)&255)<<8)|(b.get(z+2)&255);}}
    static final float[] CS=new float[12],SN=new float[12];static{for(int i=0;i<12;i++){CS[i]=(float)Math.cos(i*Math.PI/6);SN[i]=(float)Math.sin(i*Math.PI/6);}}
    static float distance(PointF a,PointF b){return (float)Math.hypot(a.x-b.x,a.y-b.y);}
    static PointF plus(PointF a,PointF b,float k){return new PointF(a.x+b.x*k,a.y+b.y*k);}
    static PointF unit(PointF a,PointF b){float l=distance(a,b);return l<.001f?new PointF():new PointF((b.x-a.x)/l,(b.y-a.y)/l);}
    static float dot(PointF a,PointF b){return a.x*b.x+a.y*b.y;}
    static float segDistance(PointF p,PointF a,PointF b){float dx=b.x-a.x,dy=b.y-a.y,l=dx*dx+dy*dy;float k=l<1?0:Math.max(0,Math.min(1,((p.x-a.x)*dx+(p.y-a.y)*dy)/l));return (float)Math.hypot(p.x-a.x-k*dx,p.y-a.y-k*dy);}
    static int red(int c){return c>>16&255;}static int green(int c){return c>>8&255;}static int blue(int c){return c&255;}
    static int dist(int a,int b){return Math.abs(red(a)-red(b))+Math.abs(green(a)-green(b))+Math.abs(blue(a)-blue(b));}
    static boolean white(int c){int hi=Math.max(red(c),Math.max(green(c),blue(c))),lo=Math.min(red(c),Math.min(green(c),blue(c)));return lo>145&&hi-lo<65;}
    static boolean saturated(int c){return Math.max(red(c),Math.max(green(c),blue(c)))-Math.min(red(c),Math.min(green(c),blue(c)))>70;}
    static boolean dark(int c){return Math.max(red(c),Math.max(green(c),blue(c)))<85;}
    static int med(int[] a){Arrays.sort(a);return a[a.length/2];}
    static class Ball{PointF p;float score,wh,dk,sat;Ball(float x,float y,float s,float wh,float dk,float sat){p=new PointF(x,y);score=s;this.wh=wh;this.dk=dk;this.sat=sat;}int type(){return dk>.57f&&wh<.25f?3:wh>.20f?2:1;}}
    static class Shot{Ball target;PointF ghost,pocket,bank;float score;Shot(Ball t,PointF g,PointF p,PointF b,float s){target=t;ghost=g;pocket=p;bank=b;score=s;}}
    static class Result{final ArrayList<Ball> balls;final Ball cue;final Shot shot;final float r;final RectF table;Result(ArrayList<Ball> b,Ball c,Shot s,float r,RectF t){balls=b;cue=c;shot=s;this.r=r;table=t;}}
    static boolean inside(RectF t,PointF p,float margin){return p.x>=t.left+margin&&p.x<=t.right-margin&&p.y>=t.top+margin&&p.y<=t.bottom-margin;}
    static Ball evaluate(Frame f,RectF t,float x,float y,float r){
        int[] rs=new int[12],gs=new int[12],bs=new int[12];int ct=0;
        for(int j=0;j<12;j++){float xx=x+CS[j]*r*1.32f,yy=y+SN[j]*r*1.32f;if(!t.contains(xx,yy))continue;int c=f.rgb(xx,yy);rs[ct]=red(c);gs[ct]=green(c);bs[ct]=blue(c);ct++;}
        if(ct<6)return null;int bg=(med(Arrays.copyOf(rs,ct))<<16)|(med(Arrays.copyOf(gs,ct))<<8)|med(Arrays.copyOf(bs,ct));
        int out=0;for(int j=0;j<12;j++){float xx=x+CS[j]*r*1.32f,yy=y+SN[j]*r*1.32f;if(t.contains(xx,yy)&&dist(f.rgb(xx,yy),bg)<85)out++;}if(out<ct*.58f)return null;
        int non=0,wh=0,dk=0,sat=0,n=0;int c=f.rgb(x,y);if(dist(c,bg)>76)non++;if(white(c))wh++;if(dark(c))dk++;if(saturated(c))sat++;n++;
        for(int ring=0;ring<2;ring++){float rr=r*(ring==0?.45f:.77f);for(int j=0;j<12;j++){c=f.rgb(x+CS[j]*rr,y+SN[j]*rr);if(dist(c,bg)>76)non++;if(white(c))wh++;if(dark(c))dk++;if(saturated(c))sat++;n++;}}
        if(non<18||dist(f.rgb(x,y),bg)<48)return null;
        int edge=0,edgeN=0,outerBad=0;for(int j=0;j<12;j++){float xx=x+CS[j]*r*1.32f,yy=y+SN[j]*r*1.32f;if(!t.contains(xx,yy))continue;edgeN++;int a=f.rgb(x+CS[j]*r*.85f,y+SN[j]*r*.85f),b=f.rgb(xx,yy);if(dist(a,b)>63&&dist(b,bg)<90)edge++;if(dist(b,bg)>90)outerBad++;}
        if(edge<edgeN*.50f||outerBad>edgeN*.34f)return null;
        float score=non/(float)n+.40f*out/ct+.30f*edge/edgeN;return new Ball(x,y,score,wh/(float)n,dk/(float)n,sat/(float)n);
    }
    static Result analyze(Frame f,RectF t,int group,float factor,PointF manualCue){
        float r=Math.max(5,Math.min(t.height()/33f,t.width()/66f)*factor);float step=Math.max(2,r*.31f);ArrayList<Ball> raw=new ArrayList<>();
        for(float y=t.top+r*.78f;y<=t.bottom-r*.78f;y+=step)for(float x=t.left+r*.78f;x<=t.right-r*.78f;x+=step){Ball b=evaluate(f,t,x,y,r);if(b!=null)raw.add(b);}
        raw.sort((a,b)->Float.compare(b.score,a.score));ArrayList<Ball> balls=new ArrayList<>();
        for(Ball b:raw){boolean close=false;for(Ball q:balls)if(distance(q.p,b.p)<r*1.7f){close=true;break;}if(close)continue;
            Ball best=b;for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){Ball q=evaluate(f,t,b.p.x+i*step/3,b.p.y+j*step/3,r);if(q!=null&&q.score>best.score)best=q;}if(best.score<1.36f)continue;balls.add(best);if(balls.size()>=16)break;}
        Ball cue=null;float cueScore=-1;
        for(Ball b:balls){float s=b.wh-1.1f*b.sat;if(manualCue!=null&&distance(b.p,manualCue)<r*4)s+=1.5f*(1-distance(b.p,manualCue)/(r*4));if(b.wh>=.53f&&b.sat<.45f&&s>cueScore){cueScore=s;cue=b;}}
        if(manualCue!=null){Ball near=null;float d=r*2.5f;for(Ball b:balls){float v=distance(b.p,manualCue);if(v<d&&b.wh>.25f){near=b;d=v;}}if(near!=null)cue=near;}
        if(cue==null||cue.wh<.53f&&manualCue==null)return new Result(balls,null,null,r,t);
        PointF[] pockets={new PointF(t.left,t.top),new PointF(t.centerX(),t.top),new PointF(t.right,t.top),new PointF(t.left,t.bottom),new PointF(t.centerX(),t.bottom),new PointF(t.right,t.bottom)};
        Shot best=null;for(Ball b:balls){if(b==cue||b.wh>.78f||(group==0&&b.type()==3)||(group!=0&&group!=b.type()))continue;for(PointF p:pockets){Shot shot=makeShot(cue,b,p,null,balls,t,r);if(shot!=null&&(best==null||shot.score>best.score))best=shot;}}
        if(best==null){RectF inner=new RectF(t.left+r,t.top+r,t.right-r,t.bottom-r);for(Ball b:balls){if(b==cue||b.wh>.78f||(group==0&&b.type()==3)||(group!=0&&group!=b.type()))continue;for(PointF p:pockets)for(int side=0;side<4;side++){PointF bank=bankPoint(b.p,p,inner,side);if(bank==null||distance(bank,p)<r*4)continue;boolean nearPocket=false;for(PointF pp:pockets)if(distance(bank,pp)<r*3){nearPocket=true;break;}if(nearPocket)continue;Shot shot=makeShot(cue,b,p,bank,balls,t,r);if(shot!=null&&(best==null||shot.score>best.score))best=shot;}}}
        return new Result(balls,cue,best,r,t);
    }
    static PointF bankPoint(PointF a,PointF p,RectF t,int side){boolean vertical=side<2;float wall=side==0?t.left:side==1?t.right:side==2?t.top:t.bottom;PointF reflect=vertical?new PointF(2*wall-p.x,p.y):new PointF(p.x,2*wall-p.y);float den=vertical?reflect.x-a.x:reflect.y-a.y;if(Math.abs(den)<1)return null;float k=(wall-(vertical?a.x:a.y))/den;if(k<=0||k>=1)return null;PointF hit=new PointF(a.x+k*(reflect.x-a.x),a.y+k*(reflect.y-a.y));return inside(t,hit,-.5f)?hit:null;}
    static boolean clear(PointF a,PointF b,ArrayList<Ball> balls,Ball skip1,Ball skip2,float r){for(Ball other:balls){if(other==skip1||other==skip2)continue;if(segDistance(other.p,a,b)<r*2.02f)return false;}return true;}
    static Shot makeShot(Ball cue,Ball target,PointF pocket,PointF bank,ArrayList<Ball> balls,RectF t,float r){PointF end=bank==null?pocket:bank;PointF normal=unit(target.p,end);PointF ghost=plus(target.p,normal,-2*r);if(!inside(t,ghost,r*.78f)||distance(cue.p,ghost)<r)return null;PointF aim=unit(cue.p,ghost);float cut=dot(aim,normal);if(cut<.24f)return null;
        if(!clear(cue.p,ghost,balls,cue,target,r)||!clear(target.p,end,balls,target,cue,r)||bank!=null&&!clear(bank,pocket,balls,target,cue,r))return null;
        float length=distance(cue.p,ghost)+distance(target.p,end)+(bank==null?0:distance(bank,pocket));float s=2.3f*cut-length/t.width()-(bank==null?0:.75f);return new Shot(target,ghost,pocket,bank,s);}
    static ArrayList<PointF> rebound(PointF start,PointF dir,RectF bounds,ArrayList<Ball> balls,Ball cue,Ball target,float r){ArrayList<PointF> path=new ArrayList<>();path.add(start);PointF p=start;float dx=dir.x,dy=dir.y;for(int i=0;i<3;i++){float tx=Math.abs(dx)<.0001f?Float.POSITIVE_INFINITY:((dx>0?bounds.right:bounds.left)-p.x)/dx;float ty=Math.abs(dy)<.0001f?Float.POSITIVE_INFINITY:((dy>0?bounds.bottom:bounds.top)-p.y)/dy;float len=Math.min(tx,ty);if(!Float.isFinite(len)||len<0)break;boolean collision=false;for(Ball ball:balls){if(ball==cue||ball==target)continue;float bx=ball.p.x-p.x,by=ball.p.y-p.y;float proj=bx*dx+by*dy;float det=proj*proj-(bx*bx+by*by-4*r*r);if(det>=0&&proj>0){float hit=proj-(float)Math.sqrt(det);if(hit>0&&hit<len){len=hit;collision=true;}}}PointF q=new PointF(p.x+dx*len,p.y+dy*len);path.add(q);if(collision)break;if(tx<=ty)dx=-dx;if(ty<=tx)dy=-dy;p=new PointF(q.x+dx*.05f,q.y+dy*.05f);}return path;}
    class Guide extends View{final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);Guide(){super(OverlayService.this);}
        @Override public boolean onTouchEvent(MotionEvent e){if(edit==0)return false;if(e.getActionMasked()!=MotionEvent.ACTION_UP)return true;PointF p=new PointF(e.getRawX(),e.getRawY());if(edit==1){first=p;edit=2;status.setText("Tap bottom-right inside cushion");}else if(edit==2){RectF t=new RectF(Math.min(first.x,p.x),Math.min(first.y,p.y),Math.max(first.x,p.x),Math.max(first.y,p.y));if(t.width()<100||t.height()<70||t.width()/t.height()<1.4f||t.width()/t.height()>2.8f){edit=1;first=null;status.setText("Invalid table • mark top-left again");}else{table=t;edit=0;touchMode(false);status.setText("Detecting balls…");}}else if(edit==3){manualCue=p;edit=0;touchMode(false);status.setText("Cue marked");}invalidate();return true;}
        void line(Canvas c,PointF a,PointF b,int color,boolean dash){paint.setStyle(Paint.Style.STROKE);paint.setColor(color);paint.setStrokeWidth(dp(1.8f));paint.setStrokeCap(Paint.Cap.ROUND);paint.setPathEffect(dash?new DashPathEffect(new float[]{dp(9),dp(5)},0):null);c.drawLine(a.x,a.y,b.x,b.y,paint);paint.setPathEffect(null);}
        void circle(Canvas c,PointF a,float r,int color){paint.setColor(color);paint.setStrokeWidth(dp(1.5f));paint.setStyle(Paint.Style.STROKE);c.drawCircle(a.x,a.y,r,paint);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);int[] offset=new int[2];getLocationOnScreen(offset);c.save();c.translate(-offset[0],-offset[1]);if(edit!=0){if(first!=null&&edit==2)circle(c,first,dp(8),Color.YELLOW);c.restore();return;}Result v=result;if(!visible||v==null){c.restore();return;}if(v.cue!=null)circle(c,v.cue.p,v.r*1.12f,Color.WHITE);if(v.shot!=null){Shot s=v.shot;PointF to=s.bank==null?s.pocket:s.bank;circle(c,s.ghost,v.r,0xffeaffec);circle(c,s.target.p,v.r*1.16f,0xff60ff98);line(c,v.cue.p,s.ghost,Color.WHITE,false);line(c,s.target.p,to,0xff60ff98,false);if(s.bank!=null){circle(c,s.bank,dp(4),0xff60ff98);line(c,s.bank,s.pocket,0xff60ff98,false);}circle(c,s.pocket,v.r*1.3f,0xff60ff98);
            PointF normal=unit(s.target.p,to),incoming=unit(v.cue.p,s.ghost);float k=dot(incoming,normal);PointF tangent=new PointF(incoming.x-normal.x*k,incoming.y-normal.y*k);float mag=(float)Math.hypot(tangent.x,tangent.y);if(mag>.14f){tangent.x/=mag;tangent.y/=mag;RectF in=new RectF(v.table.left+v.r,v.table.top+v.r,v.table.right-v.r,v.table.bottom-v.r);ArrayList<PointF> path=rebound(s.ghost,tangent,in,v.balls,v.cue,s.target,v.r);for(int j=1;j<path.size();j++)line(c,path.get(j-1),path.get(j),0xff58d8ff,true);}}
            c.restore();}
    }
}
