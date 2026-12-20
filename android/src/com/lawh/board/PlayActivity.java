package com.lawh.board;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.VideoView;
import android.widget.Toast;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.graphics.Color;

// مشغّل فيديو جوه البرنامج (بدل ما نعتمد على مشغّل خارجي) — بيكمل من آخر موضع تشغيل (#18)
public class PlayActivity extends Activity {
    private VideoView vv;
    private String curPath = null;
    private int resumePos = 0;
    private android.media.MediaPlayer mediaPlayer = null;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String path = getIntent() == null ? null : getIntent().getStringExtra("path");
        if (path == null || path.length() == 0) {
            Toast.makeText(this, "مفيش مسار للفيديو", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        curPath = path;
        resumePos = getSharedPreferences("lawh_player", 0).getInt("pos_" + path, 0);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        vv = new VideoView(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.gravity = android.view.Gravity.CENTER;
        root.addView(vv, lp);

        MediaController mc = new MediaController(this);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);

        Button close = new Button(this);
        close.setText(Strings.tr("رجوع"));
        close.setContentDescription(Strings.tr("رجوع"));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2);
        bp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
        bp.setMargins(16, 16, 16, 16);
        root.addView(close, bp);

        Button share = new Button(this);
        share.setText(Strings.english ? "Share" : "مشاركة");
        share.setContentDescription(Strings.english ? "Share video" : "مشاركة الفيديو");
        FrameLayout.LayoutParams sp2 = new FrameLayout.LayoutParams(-2, -2);
        sp2.gravity = android.view.Gravity.TOP | android.view.Gravity.RIGHT;
        sp2.setMargins(16, 16, 16, 16);
        root.addView(share, sp2);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    java.io.File f = new java.io.File(curPath);
                    android.net.Uri uri = ShareProvider.uriFor(PlayActivity.this, f);
                    if (uri == null) return;
                    android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
                    i.setType(Limits.mimeFor(f.getName()));
                    i.putExtra(android.content.Intent.EXTRA_STREAM, uri);
                    i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(android.content.Intent.createChooser(i, Strings.english ? "Share video" : "مشاركة الفيديو"));
                } catch (Exception e) { }
            }
        });

        final Button speed = new Button(this);
        speed.setText("1x");
        speed.setContentDescription(Strings.english ? "Playback speed" : "سرعة التشغيل");
        FrameLayout.LayoutParams sdp = new FrameLayout.LayoutParams(-2, -2);
        sdp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.RIGHT;
        sdp.setMargins(16, 16, 16, 96);
        root.addView(speed, sdp);
        final float[] speeds = {1f, 1.25f, 1.5f, 2f, 0.75f};
        final int[] sidx = {0};
        speed.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sidx[0] = (sidx[0] + 1) % speeds.length;
                speed.setText(speeds[sidx[0]] + "x");
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 23 && mediaPlayer != null) {
                        mediaPlayer.setPlaybackParams(new android.media.PlaybackParams().setSpeed(speeds[sidx[0]]));
                    }
                } catch (Exception e) { }
            }
        });
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });

        setContentView(root);

        vv.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
            public void onPrepared(android.media.MediaPlayer mp) {
                mediaPlayer = mp;
                if (resumePos > 0) {
                    try { vv.seekTo(resumePos); } catch (Exception e) { }
                }
                vv.start();
            }
        });
        vv.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
            public void onCompletion(android.media.MediaPlayer mp) {
                getSharedPreferences("lawh_player", 0).edit().remove("pos_" + curPath).apply();   // خلص من الأول لآخره — المرة الجاية من البداية
            }
        });
        vv.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
            public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                // صيغة/ترميز مش مدعوم من مشغّل أندرويد الداخلي — نعرض مشغّل خارجي بدل رسالة مقفولة
                try {
                    java.io.File f = new java.io.File(curPath);
                    android.net.Uri uri = ShareProvider.uriFor(PlayActivity.this, f);
                    if (uri != null) {
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                        i.setDataAndType(uri, Limits.mimeFor(f.getName()));
                        i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        Toast.makeText(PlayActivity.this,
                                Strings.english ? "This video format is not supported inside the app — opening an external player"
                                        : "صيغة الفيديو دي مش مدعومة جوه البرنامج — هفتحها بمشغّل خارجي",
                                Toast.LENGTH_LONG).show();
                        startActivity(android.content.Intent.createChooser(i,
                                Strings.english ? "Play video with" : "شغّل الفيديو بـ"));
                        finish();
                        return true;
                    }
                } catch (Exception e) { }
                Toast.makeText(PlayActivity.this,
                        Strings.english ? "Could not play this video (unsupported format/codec)"
                                : "مش عارف أشغّل الفيديو — الصيغة أو الترميز مش مدعوم على الجهاز",
                        Toast.LENGTH_LONG).show();
                return true;
            }
        });
        try {
            vv.setVideoPath(path);
            vv.requestFocus();
        } catch (Exception e) {
            Toast.makeText(this, "مش عارف أفتح الملف: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            if (vv != null && curPath != null) {
                getSharedPreferences("lawh_player", 0).edit().putInt("pos_" + curPath, vv.getCurrentPosition()).apply();
            }
        } catch (Exception e) { }
    }
}
