package git.artdeell.mojo.wardrobe;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;

/**
 * Rotatable 3D preview of a Minecraft skin, drawn by a small software renderer (no GL).
 * Every box face is a parallelogram on screen (orthographic camera), so a pixel maps back to a skin texel with a
 * 2x2 inverse. Faces are drawn into a colour buffer with a real depth buffer, so overlapping parts (arms in front
 * of the body, the cape behind it, hat over head) are always in the right order, and every face is lit a little
 * differently so the model reads as 3D. Drag to rotate; it turns slowly on its own until the first touch.
 */
public class SkinPreviewView extends View {
    private static final float AUTO_SPIN_DEG_PER_SEC = 24f;
    /** Most pixels the colour buffer may have; a bigger view is drawn smaller and scaled up */
    private static final int MAX_BUFFER_PIXELS = 600_000;
    private static final float EDGE = 0.004f;

    // Shared by all views: they are only ever drawn one after the other on the main thread
    private static int[] sColor = new int[0];
    private static float[] sDepth = new float[0];

    private final Paint mPaint = new Paint();
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mDst = new RectF();

    private Bitmap mSkin;
    @Nullable private Bitmap mCape;
    private int[] mSkinPx = new int[0], mCapePx = new int[0];
    private int mSkinW, mSkinH, mCapeW, mCapeH;
    private boolean mSlim;
    private List<Face> mFaces = new ArrayList<>();
    private String mPlaceholder = "";

    private Bitmap mFrame;
    private int mFw, mFh;
    private boolean mDirty = true, mTexDirty = true;

    private float mYaw = -28f;
    private float mPitch = 12f;
    private boolean mAutoSpin = true;
    private float mLastX, mLastY;

    // ---- 3D editing
    /** Body parts, in the order used by setPartEnabled */
    public static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;
    /** Which skin layer a touch edits: both (what you see), base only, or only the outer layer */
    public static final int LAYER_BOTH = 0, LAYER_BASE = 1, LAYER_OUTER = 2;

    public interface EditListener {
        void onStrokeStart();
        void onPaint(int texelX, int texelY);
        void onStrokeEnd();
    }

    private final boolean[] mPartOn = {true, true, true, true, true, true};
    private final List<Face> mVisible = new ArrayList<>();
    private int mLayerMode = LAYER_BOTH;
    private float mZoom = 1f;
    private boolean mEditMode, mMulti, mPainting;
    private float mLastDist;
    @Nullable private EditListener mEditListener;
    private long mLastFrame;

    private static final class Face {
        // Origin of the face and its two edges in model space (Minecraft pixel units), y up
        float ox, oy, oz, ux, uy, uz, vx, vy, vz;
        float nx, ny, nz;
        int sx, sy, sw, sh;
        int part, layer;
        boolean cape;
        // Filled in per frame, in colour buffer pixels. z grows toward the viewer.
        float ax, ay, az, bx, by, bz, cx, cy, cz;
        float shade;
    }

    public SkinPreviewView(Context context) {
        this(context, null);
    }

    public SkinPreviewView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        // Pixel art must stay crisp
        mPaint.setFilterBitmap(false);
        mPaint.setAntiAlias(false);
        mTextPaint.setColor(Color.parseColor("#9FAB96"));
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        mTextPaint.setTextSize(14f * context.getResources().getDisplayMetrics().scaledDensity);
    }

    /** Text shown while there is no skin to draw */
    public void setPlaceholder(String text) {
        mPlaceholder = text == null ? "" : text;
        invalidate();
    }

    /** @param skin a 64x64 (or HD multiple) skin, already converted from the legacy 64x32 layout */
    public void setSkin(@Nullable Bitmap skin, boolean slim) {
        if(skin != null && skin.getWidth() == 64 && skin.getHeight() == 32) {
            // An old 64x32 skin has no lower half: expand it, otherwise legs and left arm would be missing
            try { skin = SkinStore.normalize(skin); } catch (java.io.IOException ignored) {}
        }
        mSkin = skin;
        mSlim = slim;
        buildModel();
        invalidate();
    }

    /** A cape picture (64x32, a bigger copy of it, or the classic 22x17), drawn on the back of the model. null removes it. */
    public void setCape(@Nullable Bitmap cape) {
        if(cape != null && cape.getWidth() == 22 && cape.getHeight() == 17) {
            Bitmap big = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888);
            new Canvas(big).drawBitmap(cape, 0, 0, null);
            cape = big;
        }
        mCape = cape;
        buildModel();
        invalidate();
    }

    /** A still picture (for lists): no turning, no touch, seen from the front or, with fromBack, from behind */
    public void setStill(boolean fromBack) {
        mAutoSpin = false;
        mYaw = fromBack ? 155f : -28f;
        setEnabled(false);
        redraw();
    }

    public void setSlim(boolean slim) {
        if(slim == mSlim) return;
        mSlim = slim;
        buildModel();
        invalidate();
    }

    public void setPartEnabled(int part, boolean on) {
        if(part < 0 || part >= mPartOn.length) return;
        mPartOn[part] = on;
        redraw();
    }

    public boolean isPartEnabled(int part) {
        return mPartOn[part];
    }

    public void setLayerMode(int mode) {
        mLayerMode = mode;
        redraw();
    }

    public int getLayerMode() {
        return mLayerMode;
    }

    public void resetView() {
        mYaw = -28f;
        mPitch = 12f;
        mZoom = 1f;
        redraw();
    }

    /** In edit mode one finger paints and two fingers rotate / zoom the model. */
    public void setEditMode(boolean edit, @Nullable EditListener listener) {
        mEditMode = edit;
        mEditListener = listener;
        if(edit) mAutoSpin = false;
        redraw();
    }

    /**
     * Finds the skin pixel under a screen point: the front-most face wins. Transparent pixels of the outer layer let
     * the touch through to what is below, unless only the outer layer is being edited.
     */
    private boolean pick(float x, float y, int[] out) {
        if(mSkin == null || mFw == 0 || getWidth() == 0) return false;
        float px = x * mFw / getWidth(), py = y * mFh / getHeight();
        float scaleTex = mSkinW / 64f;
        float bestZ = -Float.MAX_VALUE;
        boolean hit = false;
        for(int i = 0; i < mVisible.size(); i++) {
            Face f = mVisible.get(i);
            if(f.cape) continue;
            if(mLayerMode == LAYER_OUTER && f.layer == 0) continue;
            float abx = f.bx - f.ax, aby = f.by - f.ay, acx = f.cx - f.ax, acy = f.cy - f.ay;
            float det = abx * acy - aby * acx;
            if(Math.abs(det) < 1e-3f) continue;
            float dx = px - f.ax, dy = py - f.ay;
            float u = (dx * acy - dy * acx) / det, v = (abx * dy - aby * dx) / det;
            if(u < 0 || v < 0 || u >= 1 || v >= 1) continue;
            float z = f.az + u * (f.bz - f.az) + v * (f.cz - f.az);
            if(z <= bestZ) continue;
            int sw = Math.max(1, Math.round(f.sw * scaleTex)), sh = Math.max(1, Math.round(f.sh * scaleTex));
            int tx = Math.round(f.sx * scaleTex) + Math.min(sw - 1, (int) (u * sw));
            int ty = Math.round(f.sy * scaleTex) + Math.min(sh - 1, (int) (v * sh));
            if(tx >= mSkinW || ty >= mSkinH) continue;
            if(mLayerMode != LAYER_OUTER && f.layer == 1 && (mSkinPx[ty * mSkinW + tx] >>> 24) < 128) continue;
            bestZ = z;
            out[0] = (int) (tx / scaleTex);
            out[1] = (int) (ty / scaleTex);
            hit = true;
        }
        return hit;
    }

    private final int[] mTexel = new int[2];

    private void paintAt(float x, float y) {
        if(mEditListener != null && pick(x, y, mTexel)) mEditListener.onPaint(mTexel[0], mTexel[1]);
    }

    private boolean onEditTouch(MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if(getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mMulti = false;
                mPainting = true;
                mLastX = e.getX(); mLastY = e.getY();
                if(mEditListener != null) mEditListener.onStrokeStart();
                paintAt(mLastX, mLastY);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                mMulti = true;
                mPainting = false;
                mLastX = avgX(e); mLastY = avgY(e);
                mLastDist = spread(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if(mMulti && e.getPointerCount() >= 2) {
                    float ax = avgX(e), ay = avgY(e), d = spread(e);
                    mYaw += (ax - mLastX) * 0.6f;
                    mPitch = Math.max(-80f, Math.min(80f, mPitch + (ay - mLastY) * 0.4f));
                    if(mLastDist > 8f && d > 8f) mZoom = Math.max(0.6f, Math.min(5f, mZoom * d / mLastDist));
                    mLastX = ax; mLastY = ay; mLastDist = d;
                    redraw();
                } else if(mPainting) {
                    float dx = e.getX() - mLastX, dy = e.getY() - mLastY;
                    int steps = (int) Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)) / 3f);
                    for(int i = 1; i <= steps; i++) paintAt(mLastX + dx * i / steps, mLastY + dy * i / steps);
                    mLastX = e.getX(); mLastY = e.getY();
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP: {
                int keep = e.getActionIndex() == 0 ? 1 : 0;
                if(e.getPointerCount() > keep) { mLastX = e.getX(keep); mLastY = e.getY(keep); }
                mLastDist = 0;
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if(mPainting && mEditListener != null) mEditListener.onStrokeEnd();
                mPainting = false;
                mMulti = false;
                if(getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
        }
        return true;
    }

    private static float avgX(MotionEvent e) {
        float s = 0; for(int i = 0; i < e.getPointerCount(); i++) s += e.getX(i); return s / e.getPointerCount();
    }

    private static float avgY(MotionEvent e) {
        float s = 0; for(int i = 0; i < e.getPointerCount(); i++) s += e.getY(i); return s / e.getPointerCount();
    }

    private static float spread(MotionEvent e) {
        if(e.getPointerCount() < 2) return 0;
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    public boolean isSlim() {
        return mSlim;
    }

    // ---------------------------------------------------------------- model

    private void buildModel() {
        List<Face> faces = new ArrayList<>();
        int armW = mSlim ? 3 : 4;
        // Layer 0 is the base skin, layer 1 the overlay (hat, jacket, sleeves, pants), slightly bigger
        for(int layer = 0; layer < 2; layer++) {
            float g = layer == 0 ? 0f : 0.5f;
            // head
            int start = faces.size();
            addBox(faces, -4, 24, -4, 8, 8, 8, layer == 0 ? 0 : 32, 0, g);
            tag(faces, start, HEAD, layer);
            // body
            start = faces.size();
            addBox(faces, -4, 12, -2, 8, 12, 4, 16, layer == 0 ? 16 : 32, g);
            tag(faces, start, BODY, layer);
            // right arm (on the viewer's left), left arm
            start = faces.size();
            addBox(faces, -4 - armW, 12, -2, armW, 12, 4, 40, layer == 0 ? 16 : 32, g);
            tag(faces, start, RIGHT_ARM, layer);
            start = faces.size();
            addBox(faces, 4, 12, -2, armW, 12, 4, layer == 0 ? 32 : 48, 48, g);
            tag(faces, start, LEFT_ARM, layer);
            // right leg, left leg
            start = faces.size();
            addBox(faces, -4, 0, -2, 4, 12, 4, 0, layer == 0 ? 16 : 32, g);
            tag(faces, start, RIGHT_LEG, layer);
            start = faces.size();
            addBox(faces, 0, 0, -2, 4, 12, 4, layer == 0 ? 16 : 0, 48, g);
            tag(faces, start, LEFT_LEG, layer);
        }
        if(mCape != null) addCape(faces);
        mFaces = faces;
    }

    /**
     * The cape is a thin box (10 wide, 16 tall, 1 deep) hanging a little behind the back. Its outer side is the
     * (1,1) 10x16 part of the cape picture, the side facing the body is the (12,1) part, plus top, bottom and edges.
     */
    private static void addCape(List<Face> out) {
        final float z0 = -3.2f, z1 = -2.2f, top = 24f, bottom = 8f, h = top - bottom;
        // outside, seen from behind: u grows toward -x
        out.add(capeFace(5, top, z0, -10, 0, 0, 0, -h, 0, 0, 0, -1, 1, 1, 10, 16));
        // inside, seen from the front: u grows toward +x
        out.add(capeFace(-5, top, z1, 10, 0, 0, 0, -h, 0, 0, 0, 1, 12, 1, 10, 16));
        // character's left edge (+x) and right edge (-x)
        out.add(capeFace(5, top, z1, 0, 0, -1, 0, -h, 0, 1, 0, 0, 11, 1, 1, 16));
        out.add(capeFace(-5, top, z0, 0, 0, 1, 0, -h, 0, -1, 0, 0, 0, 1, 1, 16));
        // top and bottom
        out.add(capeFace(-5, top, z0, 10, 0, 0, 0, 0, 1, 0, 1, 0, 1, 0, 10, 1));
        out.add(capeFace(-5, bottom, z1, 10, 0, 0, 0, 0, -1, 0, -1, 0, 11, 0, 10, 1));
    }

    private static Face capeFace(float ox, float oy, float oz, float ux, float uy, float uz,
                                 float vx, float vy, float vz, float nx, float ny, float nz,
                                 int sx, int sy, int sw, int sh) {
        Face f = face(ox, oy, oz, ux, uy, uz, vx, vy, vz, nx, ny, nz, sx, sy, sw, sh);
        f.cape = true;
        f.part = BODY;
        f.layer = 0;
        return f;
    }

    private static void tag(List<Face> faces, int from, int part, int layer) {
        for(int i = from; i < faces.size(); i++) { faces.get(i).part = part; faces.get(i).layer = layer; }
    }

    /**
     * Adds the six faces of a box. (x,y,z) is its minimum corner, (w,h,d) its size and (u,v) the skin origin
     * of the box, laid out the way Minecraft unfolds it. g inflates the box on every side.
     */
    private void addBox(List<Face> out, float x, float y, float z, int w, int h, int d, int u, int v, float g) {
        float x0 = x - g, x1 = x + w + g, y0 = y - g, y1 = y + h + g, z0 = z - g, z1 = z + d + g;
        // front (+z): u grows with +x, v grows downward
        out.add(face(x0, y1, z1, x1 - x0, 0, 0, 0, -(y1 - y0), 0, 0, 0, 1, u + d, v + d, w, h));
        // back (-z): u grows with -x
        out.add(face(x1, y1, z0, -(x1 - x0), 0, 0, 0, -(y1 - y0), 0, 0, 0, -1, u + d + w + d, v + d, w, h));
        // character's right side (-x): u grows toward the front (+z)
        out.add(face(x0, y1, z0, 0, 0, z1 - z0, 0, -(y1 - y0), 0, -1, 0, 0, u, v + d, d, h));
        // character's left side (+x): u grows toward the back (-z)
        out.add(face(x1, y1, z1, 0, 0, -(z1 - z0), 0, -(y1 - y0), 0, 1, 0, 0, u + d + w, v + d, d, h));
        // top (+y): v grows toward the front (+z)
        out.add(face(x0, y1, z0, x1 - x0, 0, 0, 0, 0, z1 - z0, 0, 1, 0, u + d, v, w, d));
        // bottom (-y): v grows toward the back (-z)
        out.add(face(x0, y0, z1, x1 - x0, 0, 0, 0, 0, -(z1 - z0), 0, -1, 0, u + d + w, v, w, d));
    }

    private static Face face(float ox, float oy, float oz, float ux, float uy, float uz,
                             float vx, float vy, float vz, float nx, float ny, float nz,
                             int sx, int sy, int sw, int sh) {
        Face f = new Face();
        f.ox = ox; f.oy = oy; f.oz = oz;
        f.ux = ux; f.uy = uy; f.uz = uz;
        f.vx = vx; f.vy = vy; f.vz = vz;
        f.nx = nx; f.ny = ny; f.nz = nz;
        f.sx = sx; f.sy = sy; f.sw = sw; f.sh = sh;
        return f;
    }

    // ---------------------------------------------------------------- drawing

    /** Called by the owner after it changed the skin bitmap in place (the editor does): the picture is read again */
    @Override
    public void invalidate() {
        mTexDirty = true;
        mDirty = true;
        super.invalidate();
    }

    /** Redraw because the model turned; the skin picture itself is unchanged */
    private void redraw() {
        mDirty = true;
        super.invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mFrame = null;
        mDirty = true;
    }

    private void readTextures() {
        if(mSkin != null && !mSkin.isRecycled()) {
            mSkinW = mSkin.getWidth();
            mSkinH = mSkin.getHeight();
            if(mSkinPx.length != mSkinW * mSkinH) mSkinPx = new int[mSkinW * mSkinH];
            mSkin.getPixels(mSkinPx, 0, mSkinW, 0, 0, mSkinW, mSkinH);
        }
        if(mCape != null && !mCape.isRecycled()) {
            mCapeW = mCape.getWidth();
            mCapeH = mCape.getHeight();
            if(mCapePx.length != mCapeW * mCapeH) mCapePx = new int[mCapeW * mCapeH];
            mCape.getPixels(mCapePx, 0, mCapeW, 0, 0, mCapeW, mCapeH);
        }
        mTexDirty = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = System.nanoTime();
        float dt = mLastFrame == 0 ? 0 : (now - mLastFrame) / 1_000_000_000f;
        mLastFrame = now;
        if(dt > 0.1f) dt = 0.1f;

        if(mSkin == null || mSkin.isRecycled() || getWidth() == 0 || getHeight() == 0) {
            canvas.drawText(mPlaceholder, getWidth() / 2f, getHeight() / 2f, mTextPaint);
            return;
        }

        if(mAutoSpin) {
            mYaw += AUTO_SPIN_DEG_PER_SEC * dt;
            if(mYaw > 360f) mYaw -= 360f;
            mDirty = true;
        }
        if(mTexDirty) readTextures();
        if(mDirty || mFrame == null) render();

        mDst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(mFrame, null, mDst, mPaint);

        // Keep turning while nobody is dragging (about 30 frames a second is smooth and saves battery)
        if(mAutoSpin) postInvalidateDelayed(33);
    }

    private void render() {
        float scale = Math.min(1f, (float) Math.sqrt(MAX_BUFFER_PIXELS / (double) (getWidth() * getHeight())));
        int w = Math.max(1, Math.round(getWidth() * scale)), h = Math.max(1, Math.round(getHeight() * scale));
        if(mFrame == null || mFw != w || mFh != h) {
            mFrame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            mFw = w;
            mFh = h;
        }
        int n = w * h;
        if(sColor.length < n) { sColor = new int[n]; sDepth = new float[n]; }
        java.util.Arrays.fill(sColor, 0, n, 0);
        java.util.Arrays.fill(sDepth, 0, n, -Float.MAX_VALUE);

        // The model is 32 units tall and 16 wide; fit it with a little margin
        float unit = Math.min(h / 36f, w / 24f) * mZoom;
        float cx = w / 2f, cy = h / 2f + 16f * unit;
        double yaw = Math.toRadians(mYaw), pitch = Math.toRadians(mPitch);
        float cosY = (float) Math.cos(yaw), sinY = (float) Math.sin(yaw);
        float cosP = (float) Math.cos(pitch), sinP = (float) Math.sin(pitch);
        float lit = mEditMode ? 0.15f : 0.38f;

        mVisible.clear();
        for(Face f : mFaces) {
            if(!mPartOn[f.part] || (mLayerMode == LAYER_BASE && f.layer == 1)) continue;
            // Faces that look away are skipped
            float x1 = f.nx * cosY + f.nz * sinY;
            float z1 = -f.nx * sinY + f.nz * cosY;
            float ny = f.ny * cosP - z1 * sinP;
            float nz = f.ny * sinP + z1 * cosP;
            if(nz <= 0.0001f) continue;
            // Light from the upper left in front of the model: faces turned toward it are brighter
            float dot = -0.35f * x1 + 0.55f * ny + 0.76f * nz;
            f.shade = (1f - lit) + lit * Math.max(0f, dot);
            project(f.ox, f.oy, f.oz, f, 0, cosY, sinY, cosP, sinP, unit, cx, cy);
            project(f.ox + f.ux, f.oy + f.uy, f.oz + f.uz, f, 1, cosY, sinY, cosP, sinP, unit, cx, cy);
            project(f.ox + f.vx, f.oy + f.vy, f.oz + f.vz, f, 2, cosY, sinY, cosP, sinP, unit, cx, cy);
            mVisible.add(f);
        }
        for(int i = 0; i < mVisible.size(); i++) raster(mVisible.get(i), w, h);

        mFrame.setPixels(sColor, 0, w, 0, 0, w, h);
        mDirty = false;
    }

    private void raster(Face f, int w, int h) {
        final int[] tex = f.cape ? mCapePx : mSkinPx;
        final int texW = f.cape ? mCapeW : mSkinW, texH = f.cape ? mCapeH : mSkinH;
        if(tex.length < texW * texH || texW == 0) return;
        final float st = texW / 64f;
        final int sw = Math.max(1, Math.round(f.sw * st)), sh = Math.max(1, Math.round(f.sh * st));
        final int sx0 = Math.round(f.sx * st), sy0 = Math.round(f.sy * st);
        if(sx0 + sw > texW || sy0 + sh > texH) return;

        float abx = f.bx - f.ax, aby = f.by - f.ay, acx = f.cx - f.ax, acy = f.cy - f.ay;
        float det = abx * acy - aby * acx;
        if(Math.abs(det) < 1e-3f) return;
        float inv = 1f / det;
        float dudx = acy * inv, dvdx = -aby * inv;
        float dzu = f.bz - f.az, dzv = f.cz - f.az;
        float dx4 = f.bx + f.cx - f.ax, dy4 = f.by + f.cy - f.ay;
        int minX = Math.max(0, (int) Math.floor(Math.min(Math.min(f.ax, f.bx), Math.min(f.cx, dx4))));
        int maxX = Math.min(w - 1, (int) Math.ceil(Math.max(Math.max(f.ax, f.bx), Math.max(f.cx, dx4))));
        int minY = Math.max(0, (int) Math.floor(Math.min(Math.min(f.ay, f.by), Math.min(f.cy, dy4))));
        int maxY = Math.min(h - 1, (int) Math.ceil(Math.max(Math.max(f.ay, f.by), Math.max(f.cy, dy4))));
        final int shade = (int) (Math.min(1f, f.shade) * 256f);
        final int[] color = sColor;
        final float[] depth = sDepth;

        for(int y = minY; y <= maxY; y++) {
            float dy = y + 0.5f - f.ay;
            float dx = minX + 0.5f - f.ax;
            float u = (dx * acy - dy * acx) * inv;
            float v = (abx * dy - aby * dx) * inv;
            int idx = y * w + minX;
            for(int x = minX; x <= maxX; x++, idx++, u += dudx, v += dvdx) {
                if(u < -EDGE || v < -EDGE || u >= 1f + EDGE || v >= 1f + EDGE) continue;
                float z = f.az + u * dzu + v * dzv;
                if(z <= depth[idx]) continue;
                int tx = (int) (u * sw), ty = (int) (v * sh);
                if(tx < 0) tx = 0; else if(tx >= sw) tx = sw - 1;
                if(ty < 0) ty = 0; else if(ty >= sh) ty = sh - 1;
                int texel = tex[(sy0 + ty) * texW + sx0 + tx];
                if((texel >>> 24) < 128) continue; // see-through pixel of the outer layer
                depth[idx] = z;
                color[idx] = 0xFF000000
                        | ((((texel >> 16) & 0xFF) * shade >> 8) << 16)
                        | ((((texel >> 8) & 0xFF) * shade >> 8) << 8)
                        | (((texel & 0xFF) * shade) >> 8);
            }
        }
    }

    private static void project(float x, float y, float z, Face f, int corner,
                                float cosY, float sinY, float cosP, float sinP,
                                float unit, float cx, float cy) {
        float x1 = x * cosY + z * sinY;
        float z1 = -x * sinY + z * cosY;
        float y2 = y * cosP - z1 * sinP;
        float depth = y * sinP + z1 * cosP;
        float sx = cx + x1 * unit, sy = cy - y2 * unit;
        if(corner == 0) { f.ax = sx; f.ay = sy; f.az = depth; }
        else if(corner == 1) { f.bx = sx; f.by = sy; f.bz = depth; }
        else { f.cx = sx; f.cy = sy; f.cz = depth; }
    }

    // ---------------------------------------------------------------- touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if(!isEnabled()) return false; // list tiles: the touch belongs to the tile around it
        if(mEditMode) return onEditTouch(event);
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mAutoSpin = false;
                mLastX = event.getX();
                mLastY = event.getY();
                // Inside a ScrollView: keep the drag for the model
                if(getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                mYaw += (event.getX() - mLastX) * 0.6f;
                mPitch = Math.max(-50f, Math.min(50f, mPitch + (event.getY() - mLastY) * 0.4f));
                mLastX = event.getX();
                mLastY = event.getY();
                redraw();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if(getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mLastFrame = 0;
    }
}
