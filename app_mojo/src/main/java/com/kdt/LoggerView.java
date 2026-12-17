package com.kdt;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.mojo.LogDispatcher;
import git.artdeell.mojo.Logger;
import git.artdeell.mojo.R;

/**
 * Displays game logs. Lines are buffered off the UI thread, flushed in small batches into a RecyclerView
 * (only visible rows are laid out), coloured by level and filterable.
 */
public class LoggerView extends ConstraintLayout {
    private static final int MAX_LINES = 2000;
    private static final int MAX_LINE_CHARS = 700;
    private static final long FLUSH_MS = 120L;

    private static final int LVL_INFO = 0, LVL_WARN = 1, LVL_ERROR = 2;
    private static final int[] FILTER_MIN = {LVL_INFO, LVL_WARN, LVL_ERROR};
    private static final int[] FILTER_LABEL = {R.string.log_view_filter_all, R.string.log_view_filter_warn, R.string.log_view_filter_error};

    private static final class Line {
        final String text;
        final int level;
        final boolean spirit;
        Line(String t) {
            if(t.length() > MAX_LINE_CHARS) t = t.substring(0, MAX_LINE_CHARS) + " …";
            text = t;
            spirit = t.contains("[Spirit");
            if(t.contains("/ERROR") || t.contains("/FATAL") || t.contains("Exception") || t.contains("ERROR]")) level = LVL_ERROR;
            else if(t.contains("/WARN") || t.contains("WARN]") || t.contains("WARNING")) level = LVL_WARN;
            else level = LVL_INFO;
        }
    }

    private Logger.eventLogListener mLogListener;
    private ToggleButton mLogToggle;
    private ToggleButton mAutoscroll;
    private RecyclerView mList;
    private LinearLayoutManager mManager;
    private TextView mFilterButton;
    private final LineAdapter mAdapter = new LineAdapter();

    private final ArrayList<Line> mPending = new ArrayList<>();
    private final ArrayList<Line> mAll = new ArrayList<>();
    private final ArrayList<Line> mShown = new ArrayList<>();
    private boolean mFlushScheduled;
    private int mFilter = 0;
    private boolean mAutoScrolling = true;

    private final Runnable mFlush = new Runnable() {
        @Override
        public void run() {
            ArrayList<Line> batch;
            synchronized (mPending) {
                mFlushScheduled = false;
                if(mPending.isEmpty()) return;
                batch = new ArrayList<>(mPending);
                mPending.clear();
            }
            if(mList.getVisibility() != VISIBLE) return;
            if(batch.size() > MAX_LINES) batch = new ArrayList<>(batch.subList(batch.size() - MAX_LINES, batch.size()));
            mAll.addAll(batch);
            if(mAll.size() > MAX_LINES) mAll.subList(0, mAll.size() - MAX_LINES).clear();

            int min = FILTER_MIN[mFilter];
            int added = 0;
            for(Line l : batch) if(l.level >= min) { mShown.add(l); added++; }
            int removed = 0;
            if(mShown.size() > MAX_LINES) {
                removed = mShown.size() - MAX_LINES;
                mShown.subList(0, removed).clear();
            }
            if(removed > 0) mAdapter.notifyItemRangeRemoved(0, removed);
            if(added > 0) mAdapter.notifyItemRangeInserted(mShown.size() - added, added);
            if(mAutoScrolling && !mShown.isEmpty()) mList.scrollToPosition(mShown.size() - 1);
        }
    };

    public LoggerView(@NonNull Context context) {
        this(context, null);
    }

    public LoggerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        // Triggers the log view shown state by default when viewing it
        mLogToggle.setChecked(visibility == VISIBLE);
    }

    private void rebuildShown() {
        mShown.clear();
        int min = FILTER_MIN[mFilter];
        for(Line l : mAll) if(l.level >= min) mShown.add(l);
        mAdapter.notifyDataSetChanged();
        if(mAutoScrolling && !mShown.isEmpty()) mList.scrollToPosition(mShown.size() - 1);
    }

    private void clearAll() {
        synchronized (mPending) { mPending.clear(); }
        mAll.clear();
        mShown.clear();
        mAdapter.notifyDataSetChanged();
    }

    private void init(){
        inflate(getContext(), R.layout.view_logger, this);
        mList = findViewById(R.id.content_log_list);
        mManager = new LinearLayoutManager(getContext());
        mList.setLayoutManager(mManager);
        mList.setAdapter(mAdapter);
        mList.setItemAnimator(null);
        mList.setHasFixedSize(true);
        mList.setItemViewCacheSize(20);
        mList.setVisibility(GONE);

        mAutoscroll = findViewById(R.id.content_log_toggle_autoscroll);
        // Scrolling up by hand pauses autoscroll; reaching the bottom again resumes it.
        mList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if(state == RecyclerView.SCROLL_STATE_DRAGGING && rv.canScrollVertically(1)) {
                    setAutoscroll(false);
                } else if(state == RecyclerView.SCROLL_STATE_IDLE && !rv.canScrollVertically(1) && !mShown.isEmpty()) {
                    setAutoscroll(true);
                }
            }
        });

        mLogToggle = findViewById(R.id.content_log_toggle_log);
        mLogToggle.setOnCheckedChangeListener(
                (compoundButton, isChecked) -> {
                    mList.setVisibility(isChecked ? VISIBLE : GONE);
                    if(isChecked) {
                        LogDispatcher.setViewListener(mLogListener);
                    }else{
                        clearAll();
                        LogDispatcher.setViewListener(null); // Makes the JNI code be able to skip expensive logger callbacks
                    }
                });
        mLogToggle.setChecked(false);

        ImageButton cancelButton = findViewById(R.id.log_view_cancel);
        cancelButton.setOnClickListener(view -> LoggerView.this.setVisibility(GONE));

        mAutoscroll.setOnCheckedChangeListener((b, isChecked) -> {
            mAutoScrolling = isChecked;
            if(isChecked && !mShown.isEmpty()) mList.scrollToPosition(mShown.size() - 1);
        });
        mAutoscroll.setChecked(true);

        mFilterButton = findViewById(R.id.content_log_filter);
        mFilterButton.setOnClickListener(v -> {
            mFilter = (mFilter + 1) % FILTER_MIN.length;
            mFilterButton.setText(FILTER_LABEL[mFilter]);
            rebuildShown();
        });
        findViewById(R.id.content_log_clear).setOnClickListener(v -> clearAll());
        findViewById(R.id.content_log_copy).setOnClickListener(v -> {
            StringBuilder sb = new StringBuilder(mShown.size() * 80);
            for(Line l : mShown) sb.append(l.text).append('\n');
            ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if(cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("log", sb.toString()));
                Toast.makeText(getContext(), R.string.log_view_copied, Toast.LENGTH_SHORT).show();
            }
        });

        mLogListener = text -> {
            if(mList.getVisibility() != VISIBLE) return;
            Line line = new Line(text);
            synchronized (mPending) {
                mPending.add(line);
                if(mPending.size() > MAX_LINES * 2) mPending.subList(0, MAX_LINES).clear();
                if(mFlushScheduled) return;
                mFlushScheduled = true;
            }
            postDelayed(mFlush, FLUSH_MS);
        };
    }

    private void setAutoscroll(boolean on) {
        if(mAutoscroll.isChecked() != on) mAutoscroll.setChecked(on);
    }

    private final class LineAdapter extends RecyclerView.Adapter<LineAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView tv = new TextView(parent.getContext());
            tv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            float d = parent.getResources().getDisplayMetrics().density;
            tv.setPadding((int) (8 * d), (int) (1 * d), (int) (8 * d), (int) (1 * d));
            tv.setFocusable(false);
            tv.setTextIsSelectable(false);
            return new Holder(tv);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Line l = mShown.get(position);
            TextView tv = (TextView) h.itemView;
            tv.setText(l.text);
            tv.setTextColor(l.level == LVL_ERROR ? Color.parseColor("#FF6B6B")
                    : l.level == LVL_WARN ? Color.parseColor("#FFC857")
                    : l.spirit ? Color.parseColor("#B6F24A")
                    : Color.parseColor("#E4E8DA"));
        }

        @Override
        public int getItemCount() { return mShown.size(); }

        final class Holder extends RecyclerView.ViewHolder {
            Holder(@NonNull android.view.View v) { super(v); }
        }
    }
}
