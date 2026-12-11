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

    // ---- cape: a chain of links hanging from the shoulders, moved by a small spring simulation
    private static final int CAPE_SEGS = 8;
    private static final float CAPE_LINK = 16f / CAPE_SEGS;
    private static final float CAPE_THICK = 1.3f;
    /** Hinge: just outside the jacket layer (it reaches z = -2.5), so the cape never sinks into the body */
    private static final float HINGE_Y = 24f, HINGE_Z = -2.62f;
    private static final float REST_SWING = 0.10f, MIN_SWING = 0.03f;
    private static final float K_SWING = 60f, C_SWING = 5.5f, K_TWIST = 50f, C_TWIST = 5f, K_SWAY = 45f, C_SWAY = 4.5f;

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
    private final List<Face> mCapeFaces = new ArrayList<>();
    /** The whole cape is described by three springs: swing out (backward), twist, and sway sideways */
    private float mSwing = REST_SWING, mSwingV, mTwist, mTwistV, mSway, mSwayV;
    private final float[] mRot = new float[9];
    private float mPrevYaw, mClock;
    private boolean mStill, mCapeMoving;
    private float mCosY, mSinY, mCosP, mSinP, mUnit, mCx, mCy, mLit;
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
        mStill = true;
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
        mFaces = faces;
        buildCape();
    }

    private void resetCape() {
        mSwing = REST_SWING;
        mSwingV = mTwist = mTwistV = mSway = mSwayV = 0;
    }

    /** The faces of the cape: for every link an inner, outer and two edge faces, plus the top and the bottom */
    private void buildCape() {
        mCapeFaces.clear();
        if(mCape == null) return;
        final int rows = 16 / CAPE_SEGS;
        for(int i = 0; i < CAPE_SEGS; i++) {
            mCapeFaces.add(capeFace(12, 1 + i * rows, 10, rows));   // side that faces the body
            mCapeFaces.add(capeFace(1, 1 + i * rows, 10, rows));    // outside
            mCapeFaces.add(capeFace(11, 1 + i * rows, 1, rows));    // edge on the character's left
            mCapeFaces.add(capeFace(0, 1 + i * rows, 1, rows));     // edge on the character's right
        }
        mCapeFaces.add(capeFace(1, 0, 10, 1));    // top
        mCapeFaces.add(capeFace(11, 0, 10, 1));   // bottom
    }

    private static Face capeFace(int sx, int sy, int sw, int sh) {
        Face f = new Face();
        f.sx = sx; f.sy = sy; f.sw = sw; f.sh = sh;
        f.cape = true;
        f.part = BODY;
        f.layer = 0;
        return f;
    }

    /**
     * Moves the cape one frame forward. Three damped springs chase a target: the swing flies out while the model turns
     * (the cape trails behind) and falls back by gravity, the twist and the sideways sway lag behind the turn the other
     * way. While the model turns on its own a light breeze keeps the cape alive. The links follow one smooth curve,
     * so the cloth bends evenly instead of folding up. The cape never leans in toward the body.
     */
    private void stepCape(float dt, float yawVel, boolean breeze) {
        yawVel = Math.max(-6f, Math.min(6f, yawVel));
        float speed = Math.abs(yawVel);
        int steps = Math.max(1, Math.min(6, (int) Math.ceil(dt * 120f)));
        float h = dt / steps;
        for(int i = 0; i < steps; i++) {
            mClock += h;
            float swingT = REST_SWING + Math.min(0.5f, 0.07f * speed);
            float twistT = -0.05f * yawVel;
            float swayT = -0.03f * yawVel;
            if(breeze) {
                swingT += 0.05f * (float) Math.sin(mClock * 1.3f);
                twistT += 0.05f * (float) Math.sin(mClock * 1.1f + 1f);
                swayT += 0.04f * (float) Math.sin(mClock * 0.9f + 2f);
            }
            mSwingV += (K_SWING * (swingT - mSwing) - C_SWING * mSwingV) * h;
            mSwing += mSwingV * h;
            mTwistV += (K_TWIST * (twistT - mTwist) - C_TWIST * mTwistV) * h;
            mTwist += mTwistV * h;
            mSwayV += (K_SWAY * (swayT - mSway) - C_SWAY * mSwayV) * h;
            mSway += mSwayV * h;
            if(mSwing < MIN_SWING) { mSwing = MIN_SWING; if(mSwingV < 0) mSwingV = 0; }
            if(mSwing > 0.8f) { mSwing = 0.8f; if(mSwingV > 0) mSwingV = 0; }
            mTwist = Math.max(-0.45f, Math.min(0.45f, mTwist));
            mSway = Math.max(-0.35f, Math.min(0.35f, mSway));
        }
        float energy = Math.abs(mSwingV) + Math.abs(mTwistV) + Math.abs(mSwayV)
                + Math.abs(mSwing - REST_SWING) + Math.abs(mTwist) + Math.abs(mSway);
        mCapeMoving = breeze || energy > 0.01f;
    }

    private void rotX(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        for(int r = 0; r < 3; r++) {
            float c1 = mRot[r * 3 + 1], c2 = mRot[r * 3 + 2];
            mRot[r * 3 + 1] = c1 * c + c2 * s;
            mRot[r * 3 + 2] = -c1 * s + c2 * c;
        }
    }

    private void rotY(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        for(int r = 0; r < 3; r++) {
            float c0 = mRot[r * 3], c2 = mRot[r * 3 + 2];
            mRot[r * 3] = c0 * c - c2 * s;
            mRot[r * 3 + 2] = c0 * s + c2 * c;
        }
    }

    private void rotZ(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        for(int r = 0; r < 3; r++) {
            float c0 = mRot[r * 3], c1 = mRot[r * 3 + 1];
            mRot[r * 3] = c0 * c + c1 * s;
            mRot[r * 3 + 1] = -c0 * s + c1 * c;
        }
    }

    /** Puts a cape face in model space: the corner and edges are given in the link's own frame (hx, hy, hz = hinge) */
    private void place(Face f, float hx, float hy, float hz, float ox, float oy, float oz,
                       float ux, float uy, float uz, float vx, float vy, float vz,
                       float nx, float ny, float nz) {
        final float[] r = mRot;
        f.ox = hx + r[0] * ox + r[1] * oy + r[2] * oz;
        f.oy = hy + r[3] * ox + r[4] * oy + r[5] * oz;
        f.oz = hz + r[6] * ox + r[7] * oy + r[8] * oz;
        f.ux = r[0] * ux + r[1] * uy + r[2] * uz;
        f.uy = r[3] * ux + r[4] * uy + r[5] * uz;
        f.uz = r[6] * ux + r[7] * uy + r[8] * uz;
        f.vx = r[0] * vx + r[1] * vy + r[2] * vz;
        f.vy = r[3] * vx + r[4] * vy + r[5] * vz;
        f.vz = r[6] * vx + r[7] * vy + r[8] * vz;
        f.nx = r[0] * nx + r[1] * ny + r[2] * nz;
        f.ny = r[3] * nx + r[4] * ny + r[5] * nz;
        f.nz = r[6] * nx + r[7] * ny + r[8] * nz;
    }

    /** Lays the links out from the shoulders down, using the current angles */
    private void poseCape() {
        if(mCapeFaces.isEmpty()) return;
        java.util.Arrays.fill(mRot, 0);
        mRot[0] = mRot[4] = mRot[8] = 1;
        float hx = 0, hy = HINGE_Y, hz = HINGE_Z;
        final float L = CAPE_LINK + 0.05f, T = CAPE_THICK, W = 5f;
        float prevSwing = 0, prevTwist = 0, prevSway = 0;
        for(int i = 0; i < CAPE_SEGS; i++) {
            // angle of the bottom of this link along the curve: it grows toward the tip
            float t = (i + 1f) / CAPE_SEGS;
            float swing = mSwing * (float) Math.pow(t, 1.4), twist = mTwist * (float) Math.pow(t, 1.2), sway = mSway * (float) Math.pow(t, 1.5);
            rotX(swing - prevSwing);
            rotY(twist - prevTwist);
            rotZ(sway - prevSway);
            prevSwing = swing; prevTwist = twist; prevSway = sway;
            int k = i * 4;
            // inside (faces the body, normal +z): u grows toward +x
            place(mCapeFaces.get(k), hx, hy, hz, -W, 0, 0, 2 * W, 0, 0, 0, -L, 0, 0, 0, 1);
            // outside (normal -z), seen from behind: u grows toward -x
            place(mCapeFaces.get(k + 1), hx, hy, hz, W, 0, -T, -2 * W, 0, 0, 0, -L, 0, 0, 0, -1);
            // edge on +x: u runs from the body side to the outside
            place(mCapeFaces.get(k + 2), hx, hy, hz, W, 0, 0, 0, 0, -T, 0, -L, 0, 1, 0, 0);
            // edge on -x
            place(mCapeFaces.get(k + 3), hx, hy, hz, -W, 0, -T, 0, 0, T, 0, -L, 0, -1, 0, 0);
            if(i == 0) {
                // top: v runs toward the body
                place(mCapeFaces.get(CAPE_SEGS * 4), hx, hy, hz, -W, 0, -T, 2 * W, 0, 0, 0, 0, T, 0, 1, 0);
            }
            if(i == CAPE_SEGS - 1) {
                // bottom: v runs toward the outside
                place(mCapeFaces.get(CAPE_SEGS * 4 + 1), hx, hy, hz, -W, -L, 0, 2 * W, 0, 0, 0, 0, -T, 0, -1, 0);
            }
            // next link hangs from the bottom of this one
            hx += mRot[1] * -CAPE_LINK;
            hy += mRot[4] * -CAPE_LINK;
            hz += mRot[7] * -CAPE_LINK;
        }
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
        if(mCape != null && !mStill && dt > 0f) {
            float turned = mYaw - mPrevYaw;
            if(turned > 180f) turned -= 360f; else if(turned < -180f) turned += 360f;
            stepCape(dt, (float) Math.toRadians(turned) / dt, mAutoSpin && !mEditMode);
            mDirty = true;
        }
        mPrevYaw = mYaw;
        if(mTexDirty) readTextures();
        if(mDirty || mFrame == null) render();

        mDst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(mFrame, null, mDst, mPaint);

        // Keep going while the model turns on its own or the cape is still swinging (about 30 frames a second)
        if(mAutoSpin || mCapeMoving) postInvalidateDelayed(33);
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
        mUnit = Math.min(h / 36f, w / 24f) * mZoom;
        mCx = w / 2f;
        mCy = h / 2f + 16f * mUnit;
        double yaw = Math.toRadians(mYaw), pitch = Math.toRadians(mPitch);
        mCosY = (float) Math.cos(yaw); mSinY = (float) Math.sin(yaw);
        mCosP = (float) Math.cos(pitch); mSinP = (float) Math.sin(pitch);
        mLit = mEditMode ? 0.15f : 0.38f;

        mVisible.clear();
        for(Face f : mFaces) prepare(f);
        if(mCape != null) {
            poseCape();
            for(Face f : mCapeFaces) prepare(f);
        }
        for(int i = 0; i < mVisible.size(); i++) raster(mVisible.get(i), w, h);

        mFrame.setPixels(sColor, 0, w, 0, 0, w, h);
        mDirty = false;
    }

    /** Decides whether a face is seen, lights it and puts its corners on the screen */
    private void prepare(Face f) {
        if(!mPartOn[f.part] || (mLayerMode == LAYER_BASE && f.layer == 1)) return;
        // Faces that look away are skipped
        float x1 = f.nx * mCosY + f.nz * mSinY;
        float z1 = -f.nx * mSinY + f.nz * mCosY;
        float ny = f.ny * mCosP - z1 * mSinP;
        float nz = f.ny * mSinP + z1 * mCosP;
        if(nz <= 0.0001f) return;
        // Light from the upper left in front of the model: faces turned toward it are brighter
        float dot = -0.35f * x1 + 0.55f * ny + 0.76f * nz;
        f.shade = (1f - mLit) + mLit * Math.max(0f, dot);
        project(f.ox, f.oy, f.oz, f, 0, mCosY, mSinY, mCosP, mSinP, mUnit, mCx, mCy);
        project(f.ox + f.ux, f.oy + f.uy, f.oz + f.uz, f, 1, mCosY, mSinY, mCosP, mSinP, mUnit, mCx, mCy);
        project(f.ox + f.vx, f.oy + f.vy, f.oz + f.vz, f, 2, mCosY, mSinY, mCosP, mSinP, mUnit, mCx, mCy);
        mVisible.add(f);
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
                // a small bias: faces that touch (arm next to body) never flicker against each other
                if(z <= depth[idx] + 0.002f) continue;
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
