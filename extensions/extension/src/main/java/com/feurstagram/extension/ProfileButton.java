package com.feurstagram.extension;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

/**
 * A FeurStagram button in the header of your own profile, next to the ☰ menu:
 * one tap opens the settings, and a red dot on it says an update is waiting.
 *
 * Instagram builds that header's buttons in code, so there is no layout to
 * patch. The button is put next to the Threads shortcut instead, which only
 * your own profile has ({@link Ids#PROFILE_THREADS_BUTTON}), falling back on
 * the create ("+") button ({@link Ids#PROFILE_CREATE_BUTTON}). Hiding the
 * Threads shortcut (the "Threads button" surface) leaves it in its parent, so
 * the anchor still works then.
 *
 * Instagram rebuilds its action bars when a screen comes back, dropping views
 * it did not add: the installer runs on every layout pass and puts the button
 * back when it is gone. It never replaces the historical entry point: a
 * long-press on Home (or the first icon shown) keeps opening the settings,
 * so nothing is lost on a build where the anchor moved.
 */
final class ProfileButton {

    private ProfileButton() {}

    /** The red of Instagram's own badges. */
    private static final int DOT_COLOR = 0xFFFF3040;

    /** The injected button; a class of its own so it is told apart from Instagram's views. */
    static final class Button extends ImageView {
        private final Icon icon;
        private boolean dot;

        Button(Context context, int tint) {
            super(context);
            icon = new Icon(context, tint);
            setImageDrawable(icon);
            setScaleType(ScaleType.CENTER);
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> {
                Context activity = Settings.getActivityContext(v);
                if (activity != null) Settings.show(activity);
            });
            refresh();
        }

        /** Show or drop the dot when the pending update changed; cheap enough for every layout pass. */
        void refresh() {
            boolean pending = UpdateChecker.hasPendingUpdate();
            if (pending == dot && getContentDescription() != null) return;
            dot = pending;
            icon.setDot(pending);
            setContentDescription(pending ? "FeurStagram settings, update available" : "FeurStagram settings");
        }
    }

    /** Puts the button in the profile header whenever that header is on screen. */
    static final class Installer implements ViewTreeObserver.OnGlobalLayoutListener {
        private final ViewGroup root;

        Installer(ViewGroup root) {
            this.root = root;
        }

        @Override
        public void onGlobalLayout() {
            Context context = root.getContext();
            if (context == null) return;
            View window = root.getRootView();
            if (window == null) return;

            boolean before = true;
            View anchor = find(window, context, Ids.PROFILE_THREADS_BUTTON);
            if (anchor == null) {
                anchor = find(window, context, Ids.PROFILE_CREATE_BUTTON);
                before = false;
            }
            if (anchor == null) return; // not on your own profile right now
            ViewParent parent = anchor.getParent();
            if (!(parent instanceof ViewGroup)) return;
            ViewGroup buttons = (ViewGroup) parent;
            // Same structure check as the hiders: a container that holds the tab bar
            // is not the header's button row any more.
            if (Hiders.isAncestor(buttons, root)) {
                Health.refused("Profile settings button", "the profile header changed shape.");
                return;
            }

            for (int i = 0; i < buttons.getChildCount(); i++) {
                View child = buttons.getChildAt(i);
                if (child instanceof Button) {
                    ((Button) child).refresh();
                    return;
                }
            }

            Button button = new Button(anchor.getContext(), tintFor(anchor.getContext()));
            button.setPadding(anchor.getPaddingLeft(), anchor.getPaddingTop(),
                    anchor.getPaddingRight(), anchor.getPaddingBottom());
            button.setBackground(copyBackground(anchor));
            int index = buttons.indexOfChild(anchor) + (before ? 0 : 1);
            buttons.addView(button, Math.max(0, index), layoutParams(anchor));
        }

        private static View find(View window, Context context, String name) {
            int id = Hiders.resolveId(context, name);
            return id == 0 ? null : window.findViewById(id);
        }
    }

    /** The anchor's size and margins, so the button sits in the row like its neighbours. */
    private static ViewGroup.LayoutParams layoutParams(View anchor) {
        ViewGroup.LayoutParams source = anchor.getLayoutParams();
        int size = Settings.dp(anchor.getContext(), 44);
        if (source instanceof android.widget.LinearLayout.LayoutParams) {
            return new android.widget.LinearLayout.LayoutParams((android.widget.LinearLayout.LayoutParams) source);
        }
        if (source instanceof ViewGroup.MarginLayoutParams) {
            return new ViewGroup.MarginLayoutParams((ViewGroup.MarginLayoutParams) source);
        }
        if (source != null) return new ViewGroup.LayoutParams(source);
        return new ViewGroup.LayoutParams(size, size);
    }

    /** The anchor's ripple, when it can be shared; none otherwise. */
    private static Drawable copyBackground(View anchor) {
        Drawable background = anchor.getBackground();
        if (background == null) return null;
        Drawable.ConstantState state = background.getConstantState();
        return state == null ? null : state.newDrawable(anchor.getResources()).mutate();
    }

    /** The colour of the header's icons: the theme's primary text colour. */
    static int tintFor(Context context) {
        try {
            TypedArray values = context.obtainStyledAttributes(new int[]{android.R.attr.textColorPrimary});
            try {
                android.content.res.ColorStateList list = values.getColorStateList(0);
                if (list != null) return list.getDefaultColor();
            } finally {
                values.recycle();
            }
        } catch (Throwable ignored) {
            // fall back on the night mode below
        }
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES ? 0xFFF5F5F5 : 0xFF0C1014;
    }

    /**
     * A 24dp outlined diamond in the stroke weight of Instagram's outline icons,
     * with an optional red dot on its top-right corner. Drawn rather than borrowed
     * from Instagram's drawables, which change names between releases.
     */
    static final class Icon extends Drawable {
        private final int size;
        private final float stroke;
        private final float dotRadius;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private boolean dot;

        Icon(Context context, int tint) {
            float density = context.getResources().getDisplayMetrics().density;
            size = Math.round(24 * density);
            stroke = 2f * density;
            dotRadius = 4f * density;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(stroke);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(tint);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(DOT_COLOR);
        }

        void setDot(boolean value) {
            if (dot == value) return;
            dot = value;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            float left = b.exactCenterX() - s / 2f;
            float top = b.exactCenterY() - s / 2f;
            float inset = stroke * 1.5f;
            float l = left + inset;
            float r = left + s - inset;
            float t = top + s * 0.2f;
            float girdle = top + s * 0.42f;
            float bottom = top + s - inset;
            float cx = left + s / 2f;
            float crownL = left + s * 0.3f;
            float crownR = left + s * 0.7f;

            path.reset();
            // Outline: table, crown, then down to the point.
            path.moveTo(crownL, t);
            path.lineTo(crownR, t);
            path.lineTo(r, girdle);
            path.lineTo(cx, bottom);
            path.lineTo(l, girdle);
            path.close();
            // Girdle and the two facets meeting at the point.
            path.moveTo(l, girdle);
            path.lineTo(r, girdle);
            path.moveTo(crownL, t);
            path.lineTo(left + s * 0.4f, girdle);
            path.lineTo(cx, bottom);
            path.lineTo(left + s * 0.6f, girdle);
            path.lineTo(crownR, t);
            canvas.drawPath(path, line);

            if (dot) {
                canvas.drawCircle(left + s - dotRadius * 0.6f, top + dotRadius * 0.9f, dotRadius, dotPaint);
            }
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }

        @Override
        public void setAlpha(int alpha) {
            line.setAlpha(alpha);
            dotPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            line.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
