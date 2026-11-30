package git.artdeell.mojo.utils;

import android.content.Context;
import android.content.res.Configuration;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/**
 * A vertical list that becomes two side-by-side columns when the phone is held sideways (landscape).
 * Views added with addView() are handed out left, right, left, right... In portrait it is a plain vertical list.
 * The screens that use it only add and remove whole views, they never look at the children one by one.
 */
public class TwoColumnLayout extends LinearLayout {
    private LinearLayout mLeft;
    private LinearLayout mRight;
    private int mCount;

    public TwoColumnLayout(Context context) {
        this(context, null);
    }

    public TwoColumnLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        if(context.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            setOrientation(HORIZONTAL);
            mLeft = column(0);
            mRight = column(1);
            super.addView(mLeft, -1, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            super.addView(mRight, -1, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }else {
            setOrientation(VERTICAL);
        }
    }

    private LinearLayout column(int side) {
        LinearLayout c = new LinearLayout(getContext());
        c.setOrientation(VERTICAL);
        int pad = (int) (4 * getResources().getDisplayMetrics().density);
        c.setPadding(side == 1 ? pad : 0, 0, side == 0 ? pad : 0, 0);
        return c;
    }

    @Override
    public void addView(View child, int index, ViewGroup.LayoutParams params) {
        if(mLeft == null) {
            super.addView(child, index, params);
            return;
        }
        LinearLayout target = (mCount++ % 2 == 0) ? mLeft : mRight;
        if(params == null) params = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        else if(!(params instanceof LayoutParams)) params = new LayoutParams(params);
        target.addView(child, params);
    }

    @Override
    public void removeAllViews() {
        if(mLeft == null) {
            super.removeAllViews();
            return;
        }
        mLeft.removeAllViews();
        mRight.removeAllViews();
        mCount = 0;
    }
}
