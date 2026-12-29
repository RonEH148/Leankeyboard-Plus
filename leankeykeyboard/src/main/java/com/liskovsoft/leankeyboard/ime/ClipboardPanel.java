package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * LeanKey Plus: full clipboard manager that takes the place of the keys.
 *
 *   [All] [Pinned] [Typed]                    [Clear history] [Keep open: Off] [Close]
 *   ┌──────────┐ ┌──────────┐ ┌──────────┐
 *   │ 📌 clip   │ │ clip     │ │ clip     │   up to 200 clips + 100 pinned, newest first
 *   └──────────┘ └──────────┘ └──────────┘
 *
 * Remote: arrows move, OK pastes, hold OK (or Menu) opens the options for a clip
 * (paste, pin/unpin, put on the clipboard, delete), Back closes. Channel/Page keys jump.
 *
 * The IME window never takes focus, so all key handling is done here by hand
 * (LeanbackImeService forwards the keys while the panel is open).
 */
public final class ClipboardPanel {
    private static final int COLS = 3;
    private static final int TAB_ALL = 0, TAB_PINNED = 1, TAB_TYPED = 2;
    private static final int C_BG = 0xFF1B1C1F, C_CARD = 0xFF2A2C31, C_SEL = 0xFF1A73E8,
            C_TEXT = 0xFFE8EAED, C_DIM = 0xFF9AA0A6, C_PIN = 0xFFFBBC04, C_TAB_ON = 0xFF3C4043;

    private final LeanbackImeService mIme;
    private final RelativeLayout mRoot;
    private final float mDp;

    private LinearLayout mPanel;
    private LinearLayout mHeader;
    private TextView mHint;
    private ScrollView mScroll;
    private LinearLayout mGrid;

    private final List<TextView> mHeaderButtons = new ArrayList<>();
    private final List<Runnable> mHeaderActions = new ArrayList<>();
    private final List<TextView> mCards = new ArrayList<>();
    private final List<String> mItems = new ArrayList<>();
    private List<String> mPins = new ArrayList<>();

    private int mTab = TAB_ALL;
    private boolean mInHeader;
    private int mHeaderSel;
    private int mSel;
    /** Options for the selected clip are shown in the header row. */
    private boolean mMenu;
    private boolean mKeepOpen;
    private boolean mClearArmed;
    private boolean mLongPressDone;
    private final List<View> mHidden = new ArrayList<>();

    ClipboardPanel(LeanbackImeService ime, RelativeLayout root) {
        mIme = ime;
        mRoot = root;
        mDp = ime.getResources().getDisplayMetrics().density;
    }

    boolean isOpen() {
        return mPanel != null;
    }

    RelativeLayout getRoot() {
        return mRoot;
    }

    // ---------------------------------------------------------------------------------------------
    // open / close

    void open() {
        if (isOpen()) return;
        String primary = ClipHistory.primaryClip(mIme);
        if (primary != null) ClipHistory.addClip(mIme, primary);

        int height = mRoot.getHeight() - mRoot.getPaddingBottom();
        if (height < (int) (200 * mDp)) height = (int) (260 * mDp);

        mPanel = new LinearLayout(mIme);
        mPanel.setOrientation(LinearLayout.VERTICAL);
        mPanel.setBackgroundColor(C_BG);
        mPanel.setPadding(dp(24), dp(10), dp(24), dp(8));
        mPanel.setClickable(true);   // touches don't fall through to the keys

        mHeader = new LinearLayout(mIme);
        mHeader.setOrientation(LinearLayout.HORIZONTAL);
        mHeader.setGravity(Gravity.CENTER_VERTICAL);
        mPanel.addView(mHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        mHint = new TextView(mIme);
        mHint.setTextColor(C_DIM);
        mHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        mHint.setSingleLine(true);
        mHint.setEllipsize(TextUtils.TruncateAt.END);
        mHint.setPadding(dp(4), dp(2), dp(4), dp(4));
        mPanel.addView(mHint);

        mScroll = new ScrollView(mIme);
        mScroll.setVerticalScrollBarEnabled(true);
        mScroll.setFillViewport(true);
        mGrid = new LinearLayout(mIme);
        mGrid.setOrientation(LinearLayout.VERTICAL);
        mScroll.addView(mGrid, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mPanel.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // hide the keys (kept in the layout so the keyboard keeps its size)
        mHidden.clear();
        for (int i = 0; i < mRoot.getChildCount(); i++) {
            View v = mRoot.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE) {
                v.setVisibility(View.INVISIBLE);
                mHidden.add(v);
            }
        }

        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        mRoot.addView(mPanel, lp);

        mTab = TAB_ALL;
        mMenu = false;
        mClearArmed = false;
        mSel = 0;
        reload();
        mInHeader = mItems.isEmpty();
        mHeaderSel = 0;
        render();
    }

    void close() {
        if (!isOpen()) return;
        try {
            mRoot.removeView(mPanel);
        } catch (Throwable ignored) { }
        for (View v : mHidden) v.setVisibility(View.VISIBLE);
        mHidden.clear();
        mPanel = null;
        mCards.clear();
        mHeaderButtons.clear();
        mHeaderActions.clear();
        mIme.onClipboardPanelClosed();
    }

    // ---------------------------------------------------------------------------------------------
    // data

    private void reload() {
        mItems.clear();
        mPins = ClipHistory.pinned(mIme);
        if (mTab == TAB_PINNED) {
            mItems.addAll(mPins);
        } else if (mTab == TAB_TYPED) {
            mItems.addAll(ClipHistory.typed(mIme));
        } else {
            mItems.addAll(mPins);
            for (String s : ClipHistory.clips(mIme)) if (!mPins.contains(s)) mItems.add(s);
        }
        if (mSel >= mItems.size()) mSel = Math.max(0, mItems.size() - 1);
        buildGrid();
    }

    private void buildGrid() {
        mGrid.removeAllViews();
        mCards.clear();
        if (mItems.isEmpty()) {
            TextView empty = new TextView(mIme);
            empty.setTextColor(C_DIM);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(40), dp(16), dp(16));
            empty.setText(mTab == TAB_PINNED ? "No pinned clips yet.\nHold OK on a clip and choose Pin to keep it here."
                    : mTab == TAB_TYPED ? "Nothing typed yet.\nTexts you confirm with Go/Search show up here."
                    : "Nothing copied yet.\nCopy text in any app, or use Copy in the keyboard bar, and it shows up here.");
            mGrid.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < mItems.size(); i++) {
            if (i % COLS == 0) {
                row = new LinearLayout(mIme);
                row.setOrientation(LinearLayout.HORIZONTAL);
                mGrid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84)));
            }
            final int index = i;
            String text = mItems.get(i);
            boolean pinned = mPins.contains(text);
            TextView card = new TextView(mIme);
            card.setTextColor(C_TEXT);
            card.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            card.setMaxLines(3);
            card.setEllipsize(TextUtils.TruncateAt.END);
            card.setGravity(Gravity.START | Gravity.TOP);
            card.setPadding(dp(12), dp(8), dp(12), dp(8));
            String oneLine = (text.length() > 400 ? text.substring(0, 400) : text).replace('\n', ' ').trim();
            String size = text.length() > 400 ? "[" + String.format(java.util.Locale.US, "%,d", text.length()) + " chars] " : "";
            card.setText((pinned ? "📌 " : "") + size + oneLine);
            card.setOnClickListener(v -> {           // touch / mouse
                mInHeader = false;
                mSel = index;
                paste(mItems.get(index), mKeepOpen);
            });
            card.setOnLongClickListener(v -> {
                mInHeader = false;
                mSel = index;
                openMenu();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            row.addView(card, lp);
            mCards.add(card);
        }
        // fill the last row so cards keep their width
        int rest = (COLS - mItems.size() % COLS) % COLS;
        for (int i = 0; i < rest; i++) {
            View spacer = new View(mIme);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            row.addView(spacer, lp);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // header

    private void buildHeader() {
        mHeader.removeAllViews();
        mHeaderButtons.clear();
        mHeaderActions.clear();
        if (mMenu && !mItems.isEmpty()) {
            final String text = mItems.get(mSel);
            final boolean pinned = mPins.contains(text);
            addHeader("Paste", () -> paste(text, false), false);
            addHeader("Paste, keep open", () -> paste(text, true), false);
            addHeader(pinned ? "Unpin" : "📌 Pin", () -> togglePin(text), false);
            addHeader("Copy to clipboard", () -> {
                ClipHistory.copy(mIme, text);
                toast("On the clipboard");
                closeMenu(true);
            }, false);
            addHeader("🗑 Delete", () -> delete(text), false);
            addHeader("Cancel", () -> closeMenu(false), false);
            return;
        }
        addHeader("All", () -> switchTab(TAB_ALL), mTab == TAB_ALL);
        addHeader("📌 Pinned", () -> switchTab(TAB_PINNED), mTab == TAB_PINNED);
        addHeader("🕘 Typed", () -> switchTab(TAB_TYPED), mTab == TAB_TYPED);
        View gap = new View(mIme);
        mHeader.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
        addHeader(mClearArmed ? "Press again to clear" : (mTab == TAB_TYPED ? "Clear typed" : "Clear history"),
                this::clearPressed, false);
        addHeader(mKeepOpen ? "Keep open: On" : "Keep open: Off", () -> {
            mKeepOpen = !mKeepOpen;
            render();
        }, false);
        addHeader("✕ Close", this::close, false);
    }

    private void addHeader(String label, final Runnable action, boolean active) {
        TextView b = new TextView(mIme);
        b.setText(label);
        b.setTextColor(C_TEXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), 0, dp(14), 0);
        if (active) b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTag(active);
        final int index = mHeaderButtons.size();
        b.setOnClickListener(v -> {
            mInHeader = true;
            mHeaderSel = index;
            action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.setMargins(dp(4), 0, dp(4), 0);
        mHeader.addView(b, lp);
        mHeaderButtons.add(b);
        mHeaderActions.add(action);
    }

    // ---------------------------------------------------------------------------------------------
    // drawing

    private void render() {
        if (!isOpen()) return;
        buildHeader();
        if (mHeaderSel >= mHeaderButtons.size()) mHeaderSel = mHeaderButtons.size() - 1;
        if (mHeaderSel < 0) mHeaderSel = 0;
        if (mItems.isEmpty()) mInHeader = true;

        for (int i = 0; i < mHeaderButtons.size(); i++) {
            TextView b = mHeaderButtons.get(i);
            boolean sel = mInHeader && i == mHeaderSel;
            boolean active = Boolean.TRUE.equals(b.getTag());
            b.setBackground(round(sel ? C_SEL : active ? C_TAB_ON : 0x00000000, 18, 0));
        }
        for (int i = 0; i < mCards.size(); i++) {
            boolean sel = !mInHeader && i == mSel;
            boolean pinned = mPins.contains(mItems.get(i));
            mCards.get(i).setBackground(round(sel ? C_SEL : C_CARD, 12, pinned ? C_PIN : 0));
            mCards.get(i).setScaleX(sel ? 1.03f : 1f);
            mCards.get(i).setScaleY(sel ? 1.03f : 1f);
        }

        String count = mItems.size() + (mTab == TAB_PINNED ? " pinned" : mTab == TAB_TYPED ? " typed" : " clips");
        if (mMenu) {
            mHint.setText("Options for this clip  ·  Back: cancel");
        } else if (mInHeader) {
            mHint.setText(count + "  ·  ▼ to the clips  ·  Back: close");
        } else {
            mHint.setText(count + "  ·  OK: paste  ·  Hold OK / Menu: pin, delete…  ·  Back: close");
        }
        scrollToSelection();
    }

    private void scrollToSelection() {
        if (mInHeader || mSel >= mCards.size()) return;
        final View row = (View) mCards.get(mSel).getParent();
        mScroll.post(() -> {
            if (mScroll == null) return;
            int top = row.getTop(), bottom = row.getBottom(), h = mScroll.getHeight();
            int y = mScroll.getScrollY();
            if (top < y) mScroll.smoothScrollTo(0, top);
            else if (bottom > y + h) mScroll.smoothScrollTo(0, bottom - h);
        });
    }

    private GradientDrawable round(int color, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radiusDp));
        d.setColor(color);
        if (strokeColor != 0) d.setStroke(dp(2), strokeColor);
        return d;
    }

    // ---------------------------------------------------------------------------------------------
    // keys

    /** @return true if the key was used by the panel (always, while it's open). */
    boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!isOpen()) return false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (event.getRepeatCount() == 0) {
                    mLongPressDone = false;
                    event.startTracking();
                } else if (!mLongPressDone && !mInHeader && !mMenu) {
                    mLongPressDone = true;   // held OK on a clip
                    openMenu();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: move(0, -1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: move(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(1, 0); return true;
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                move(-3, 0); return true;
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                move(3, 0); return true;
            case KeyEvent.KEYCODE_MOVE_HOME:
                mInHeader = false; mSel = 0; render(); return true;
            case KeyEvent.KEYCODE_MOVE_END:
                mInHeader = false; mSel = Math.max(0, mItems.size() - 1); render(); return true;
            default:
                return true;   // Back, Menu and everything else are handled on key up
        }
    }

    boolean onKeyUp(int keyCode, KeyEvent event) {
        if (!isOpen()) return false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (mLongPressDone) {
                    mLongPressDone = false;
                    return true;
                }
                if (mInHeader) {
                    if (mHeaderSel < mHeaderActions.size()) mHeaderActions.get(mHeaderSel).run();
                } else if (mSel < mItems.size()) {
                    paste(mItems.get(mSel), mKeepOpen);
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                if (mMenu) closeMenu(false);
                else if (!mInHeader) openMenu();
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_DEL:
                if (mMenu) closeMenu(false);
                else close();
                return true;
            default:
                return true;
        }
    }

    private void move(int rows, int cols) {
        if (mClearArmed) {
            mClearArmed = false;
        }
        if (mInHeader) {
            if (cols != 0) {
                mHeaderSel = Math.max(0, Math.min(mHeaderButtons.size() - 1, mHeaderSel + cols));
            } else if (rows > 0 && !mItems.isEmpty()) {
                mInHeader = false;
                if (mMenu) closeMenu(false);   // leaving the options: back to the clip
            }
            render();
            return;
        }
        int n = mItems.size();
        if (n == 0) { mInHeader = true; render(); return; }
        if (cols != 0) {
            mSel = Math.max(0, Math.min(n - 1, mSel + cols));
        } else if (rows < 0) {
            int target = mSel + rows * COLS;
            if (target < 0) {
                if (mSel < COLS || rows == -1) {
                    mInHeader = true;   // up from the first row: the header
                } else {
                    mSel = mSel % COLS;
                }
            } else {
                mSel = target;
            }
        } else if (rows > 0) {
            int target = mSel + rows * COLS;
            int lastRow = (n - 1) / COLS;
            if (target < n) mSel = target;
            else if (mSel / COLS < lastRow) mSel = n - 1;
        }
        render();
    }

    // ---------------------------------------------------------------------------------------------
    // actions

    private void openMenu() {
        if (mItems.isEmpty()) return;
        mMenu = true;
        mInHeader = true;
        mHeaderSel = 0;
        render();
    }

    private void closeMenu(boolean rebuild) {
        mMenu = false;
        mInHeader = false;
        if (rebuild) reload();
        render();
    }

    private void switchTab(int tab) {
        if (mTab == tab) return;
        mTab = tab;
        mSel = 0;
        mClearArmed = false;
        reload();
        mHeaderSel = tab;
        render();
    }

    private void paste(String text, boolean keepOpen) {
        InputConnection ic = mIme.getCurrentInputConnection();
        if (ic == null) {
            toast("No text field");
            return;
        }
        ic.commitText(text, 1);   // replaces the selection, if any
        if (mTab != TAB_TYPED && !mPins.contains(text)) ClipHistory.addClip(mIme, text);   // most recently used first
        if (keepOpen) {
            toast("Pasted");
            mMenu = false;
            mInHeader = false;
            render();
        } else {
            close();
        }
    }

    private void togglePin(String text) {
        if (mPins.contains(text)) {
            ClipHistory.unpin(mIme, text);
            toast("Unpinned");
        } else if (ClipHistory.pin(mIme, text)) {
            if (mTab == TAB_ALL) mSel = 0;   // pinned clips are listed first
            toast("Pinned");
        } else {
            toast("Pinned list is full (" + ClipHistory.MAX_PINNED + ")");
        }
        closeMenu(true);
    }

    private void delete(String text) {
        if (mTab == TAB_TYPED) ClipHistory.removeTyped(mIme, text);
        else ClipHistory.removeClip(mIme, text);
        toast("Deleted");
        closeMenu(true);
    }

    private void clearPressed() {
        if (!mClearArmed) {
            mClearArmed = true;
            render();
            return;
        }
        mClearArmed = false;
        if (mTab == TAB_TYPED) {
            for (String s : ClipHistory.typed(mIme)) ClipHistory.removeTyped(mIme, s);
            toast("Typing history cleared");
        } else {
            ClipHistory.clearUnpinned(mIme);
            toast("Clipboard history cleared (pinned clips kept)");
        }
        mSel = 0;
        reload();
        render();
    }

    private void toast(String s) {
        try { Toast.makeText(mIme, s, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
    }

    private int dp(int v) {
        return (int) (v * mDp + 0.5f);
    }
}
