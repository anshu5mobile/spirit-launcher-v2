package git.artdeell.mojo.wardrobe;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import git.artdeell.mojo.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Full screen cape editor: a pixel editor for the 64x32 cape picture with a live 3D preview on the player.
 * EXTRA_IN is an optional cape picture to start from, EXTRA_SKIN the skin shown in the preview, EXTRA_OUT where the
 * result (a 64x32 PNG) is written. Finishes with RESULT_OK when saved.
 */
public class CapeEditorActivity extends AppCompatActivity {
    public static final String EXTRA_IN = "in";
    public static final String EXTRA_OUT = "out";
    public static final String EXTRA_SKIN = "skin";
    public static final String EXTRA_SLIM = "slim";

    private static final int BG = 0xFF0A0C09, CARD = 0xFF141812, LIME = 0xFFA6F03A, TEXT = 0xFFEAF2E0;
    private static final String[] PALETTE = {
            "#000000", "#FFFFFF", "#7F7F7F", "#4A3728", "#8B5A2B", "#C0392B", "#E67E22", "#F1C40F",
            "#A6F03A", "#27AE60", "#16A085", "#2980B9", "#8E44AD", "#E84393", "#1B1F3B", "#5C6BC0"};

    private SkinEditorView mEditor;
    private SkinPreviewView mPreview;
    private TextView mUndo, mRedo, mGuideChip;
    private final TextView[] mTools = new TextView[4];
    private View mColorPreview;
    private String mOut;
    private boolean mPreviewQueued;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mOut = getIntent().getStringExtra(EXTRA_OUT);
        if(mOut == null) { finish(); return; }

        // Start picture: a 64x64 canvas of which the top 64x32 is the cape
        Bitmap start = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        String in = getIntent().getStringExtra(EXTRA_IN);
        Bitmap given = in == null ? null : BitmapFactory.decodeFile(in);
        if(given != null) {
            Canvas c = new Canvas(start);
            if(given.getWidth() > 64) {
                // bigger (HD) capes are shown at 64 pixels wide
                given = Bitmap.createScaledBitmap(given, 64, Math.max(1, given.getHeight() * 64 / given.getWidth()), false);
            }
            c.drawBitmap(given, 0, 0, null);
        }
        Bitmap skin = null;
        String skinPath = getIntent().getStringExtra(EXTRA_SKIN);
        if(skinPath != null) skin = BitmapFactory.decodeFile(skinPath);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int pad = dp(8);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.spirit_cape_editor_title);
        title.setTextColor(TEXT);
        title.setTextSize(18);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(6), dp(4), dp(6), dp(8));
        root.addView(title);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = new LinearLayout(this);
        scroll.addView(tools);
        root.addView(scroll);
        int[] toolIds = {SkinEditorView.PEN, SkinEditorView.ERASER, SkinEditorView.PICKER, SkinEditorView.FILL};
        int[] toolNames = {R.string.spirit_editor_pen, R.string.spirit_editor_eraser, R.string.spirit_editor_picker, R.string.spirit_editor_fill};
        for(int i = 0; i < 4; i++) {
            final int tool = toolIds[i];
            mTools[i] = chip(getString(toolNames[i]), v -> selectTool(tool));
            tools.addView(mTools[i]);
        }
        mUndo = chip(getString(R.string.spirit_editor_undo), v -> mEditor.undo());
        mRedo = chip(getString(R.string.spirit_editor_redo), v -> mEditor.redo());
        tools.addView(mUndo);
        tools.addView(mRedo);
        final TextView grid = chip(getString(R.string.spirit_editor_grid), null);
        grid.setOnClickListener(v -> { mEditor.setShowGrid(!mEditor.isShowGrid()); style(grid, mEditor.isShowGrid()); });
        tools.addView(grid);
        mGuideChip = chip(getString(R.string.spirit_cape_editor_guide), null);
        mGuideChip.setOnClickListener(v -> toggleGuide());
        tools.addView(mGuideChip);

        // 3D preview on the player
        mPreview = new SkinPreviewView(this);
        mPreview.setPlaceholder("");
        if(skin != null) mPreview.setSkin(skin, getIntent().getBooleanExtra(EXTRA_SLIM, false));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.9f);
        pp.topMargin = dp(8);
        root.addView(mPreview, pp);

        mEditor = new SkinEditorView(this);
        mEditor.setSkin(start);
        mEditor.setRegion(64, 32);
        mEditor.setListener(new SkinEditorView.Listener() {
            @Override public void onColorPicked(int color) { updateColor(); }
            @Override public void onHistoryChanged() { updateHistory(); }
        });
        mEditor.setOnChange(this::queuePreview);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        ep.topMargin = dp(8); ep.bottomMargin = dp(8);
        root.addView(mEditor, ep);

        HorizontalScrollView palScroll = new HorizontalScrollView(this);
        palScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout pal = new LinearLayout(this);
        pal.setGravity(Gravity.CENTER_VERTICAL);
        palScroll.addView(pal);
        mColorPreview = new View(this);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(40), dp(40));
        cp.rightMargin = dp(10);
        mColorPreview.setLayoutParams(cp);
        mColorPreview.setOnClickListener(v -> askColor());
        pal.addView(mColorPreview);
        for(String hex : PALETTE) {
            final int color = Color.parseColor(hex);
            View sw = new View(this);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(32), dp(32));
            sp.rightMargin = dp(6);
            sw.setLayoutParams(sp);
            sw.setBackground(round(color, 0xFF3A4236, 6));
            sw.setOnClickListener(v -> { mEditor.setColor(color); updateColor(); });
            pal.addView(sw);
        }
        root.addView(palScroll);

        LinearLayout bottom = new LinearLayout(this);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(10);
        bottom.setLayoutParams(bp);
        bottom.addView(button(getString(android.R.string.cancel), false, v -> finish()), new LinearLayout.LayoutParams(0, dp(48), 1f));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, dp(48), 1f);
        dl.leftMargin = dp(8);
        bottom.addView(button(getString(R.string.spirit_editor_done), true, v -> save()), dl);
        root.addView(bottom);

        setContentView(root);
        final int padL = root.getPaddingLeft(), padT = root.getPaddingTop(), padR = root.getPaddingRight(), padB = root.getPaddingBottom();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars() | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            v.setPadding(padL + bars.left, padT + bars.top, padR + bars.right, padB + bars.bottom);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(root);

        mEditor.setCapeGuide(true);
        style(mGuideChip, true);
        selectTool(SkinEditorView.PEN);
        updateColor();
        updateHistory();
        pushPreview();
    }

    private boolean mGuideShown = true;

    private void toggleGuide() {
        mGuideShown = !mGuideShown;
        mEditor.setCapeGuide(mGuideShown);
        style(mGuideChip, mGuideShown);
    }

    /** The preview is rebuilt at most every 60 ms while painting */
    private void queuePreview() {
        if(mPreviewQueued) return;
        mPreviewQueued = true;
        mPreview.postDelayed(() -> { mPreviewQueued = false; pushPreview(); }, 60);
    }

    private void pushPreview() {
        mPreview.setCape(Bitmap.createBitmap(mEditor.getBitmapRef(), 0, 0, 64, 32));
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView chip(String text, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(6);
        t.setLayoutParams(p);
        t.setOnClickListener(l);
        style(t, false);
        return t;
    }

    private void style(TextView t, boolean on) {
        t.setBackground(round(on ? LIME : CARD, on ? LIME : 0xFF2A3026, 16));
        t.setTextColor(on ? 0xFF0A0C09 : TEXT);
    }

    private TextView button(String text, boolean primary, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(primary ? LIME : CARD, primary ? LIME : 0xFF2A3026, 24));
        t.setTextColor(primary ? 0xFF0A0C09 : TEXT);
        t.setOnClickListener(l);
        return t;
    }

    private void selectTool(int tool) {
        mEditor.setTool(tool);
        for(int i = 0; i < 4; i++) style(mTools[i], i == tool);
    }

    private void updateColor() { mColorPreview.setBackground(round(mEditor.getColor(), LIME, 8)); }

    private void updateHistory() {
        mUndo.setAlpha(mEditor.canUndo() ? 1f : 0.4f);
        mRedo.setAlpha(mEditor.canRedo() ? 1f : 0.4f);
    }

    private void askColor() {
        final EditText hex = new EditText(this);
        hex.setInputType(InputType.TYPE_CLASS_TEXT);
        hex.setSingleLine(true);
        hex.setText(String.format("#%06X", mEditor.getColor() & 0xFFFFFF));
        new AlertDialog.Builder(this)
                .setTitle(R.string.spirit_editor_color)
                .setView(hex)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    try {
                        String t = hex.getText().toString().trim();
                        if(!t.startsWith("#")) t = "#" + t;
                        mEditor.setColor(Color.parseColor(t));
                        updateColor();
                    } catch (IllegalArgumentException ignored) { /* not a colour */ }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void save() {
        Bitmap cape = Bitmap.createBitmap(mEditor.getBitmapRef(), 0, 0, 64, 32);
        try(FileOutputStream out = new FileOutputStream(new File(mOut))) {
            out.write(SkinStore.encodePng(cape));
        } catch (IOException e) {
            git.artdeell.mojo.utils.SpiritToast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
            return;
        }
        setResult(Activity.RESULT_OK, new Intent());
        finish();
    }
}
