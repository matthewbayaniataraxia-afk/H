package com.poolcoach.overlay;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){super.onCreate(b);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1);root.setPadding(dp(22),dp(20),dp(22),dp(20));root.setBackgroundColor(0xff101c25);
        TextView title=new TextView(this);title.setText("POOL COACH 2.0");title.setTextSize(28);title.setTextColor(Color.WHITE);root.addView(title);
        TextView note=new TextView(this);note.setText("Automatic practice shot geometry\n\n1. Enable floating overlay.\n2. Start and share ENTIRE SCREEN.\n3. Open your landscape practice table.\n4. Tap TABLE and mark the top-left and bottom-right inside cushion corners.\n5. Choose ANY / SOLID / STRIPE / 8 group.\n\nWhite: cue path. Green: object path. Blue: estimated cue rebound. No automatic taps. Detection and physics are approximate. Use only where assistance is permitted. Screen frames are processed locally, never stored or sent.");note.setTextSize(16);note.setTextColor(0xffd2e6eb);note.setPadding(0,dp(12),0,dp(16));root.addView(note);
        Button allow=new Button(this);allow.setText("1. Allow overlay");allow.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));root.addView(allow);
        Button start=new Button(this);start.setText("2. Start automatic coach");start.setOnClickListener(v->{if(!Settings.canDrawOverlays(this)){Toast.makeText(this,"Allow overlay first",Toast.LENGTH_SHORT).show();return;}stopService(new Intent(this,OverlayService.class));MediaProjectionManager m=getSystemService(MediaProjectionManager.class);startActivityForResult(m.createScreenCaptureIntent(),42);});root.addView(start);
        Button stop=new Button(this);stop.setText("Stop coach");stop.setOnClickListener(v->stopService(new Intent(this,OverlayService.class)));root.addView(stop);ScrollView sc=new ScrollView(this);sc.addView(root);setContentView(sc);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==42&&result==RESULT_OK&&data!=null){Intent i=new Intent(this,OverlayService.class);i.putExtra("result",result);i.putExtra("capture",data);startForegroundService(i);moveTaskToBack(true);}}
}
