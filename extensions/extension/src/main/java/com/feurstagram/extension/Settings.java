package com.feurstagram.extension;

import android.app.Activity;
import android.app.Dialog;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.AccelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Feurstagram settings, shown as a full-screen page when the Home tab (or, with
 * Home hidden, the first tab on the bar) is long-pressed. Built entirely in code
 * (no bundled resources) and persisted through {@link Config}.
 *
 * <h3>The look: Material 3 Expressive, monochrome</h3>
 * White is the only accent — no hue anywhere, so the panel reads as part of a
 * dark OS rather than as a themed app. The Expressive part is in the shapes and
 * the type: large corner radii, options grouped into "connected" lists where the
 * group's outer corners are round and the joints between rows are nearly square,
 * pill-shaped buttons, sentence-case section labels, and a tight-tracked headline.
 * This class also owns the palette, type and shape helpers the other Feurstagram
 * surfaces ({@link UpdateChecker}, {@link Onboarding}) draw with, so the design
 * only lives in one place.
 *
 * <h3>Fitting any screen</h3>
 * Instagram targets a recent SDK, so its windows are edge-to-edge: system bars
 * and display cutouts overlap the dialog and nothing is inset for us. Every
 * Feurstagram window therefore goes through {@link #applyWindowInsets} and pads
 * itself — otherwise the action buttons sit under a three-button navigation bar
 * and the scroll area runs off the bottom of the screen. Content that can grow
 * (the settings list, a release-notes block) lives in a scroller bounded by what
 * is actually on screen, so a short screen or landscape shrinks it instead of
 * pushing the buttons away.
 */
public final class Settings {

    // --- Colour: a neutral dark scheme with white as the single accent --------

    /** Page background. */
    public static final int SURFACE = 0xFF0E0E0E;
    /** Cards, list rows. */
    public static final int SURFACE_CONTAINER = 0xFF1B1B1B;
    /** One step up: tonal buttons, the raised confirm card. */
    public static final int SURFACE_CONTAINER_HIGH = 0xFF262626;
    public static final int ON_SURFACE = 0xFFF4F4F4;
    public static final int ON_SURFACE_VARIANT = 0xFFABABAB;
    public static final int OUTLINE = 0xFF757575;
    public static final int OUTLINE_VARIANT = 0xFF3A3A3A;
    /** The accent. Monochrome by design: white. */
    public static final int PRIMARY = 0xFFFFFFFF;
    public static final int ON_PRIMARY = 0xFF101010;
    /**
     * Destructive actions. A monochrome scheme has no red to lean on, so they
     * carry the same accent and are distinguished by their wording instead.
     */
    public static final int ERROR = 0xFFFFFFFF;
    public static final int ON_ERROR = 0xFF101010;
    public static final int DIVIDER = 0xFF2A2A2A;
    public static final int RIPPLE = 0x26FFFFFF;

    // --- Shape: the M3 Expressive corner scale --------------------------------

    /** Dialog / card corners. */
    private static final float CORNER_XL = 28f;
    /** The outer corners of a connected list group. */
    private static final float CORNER_L = 24f;
    /** The joints inside a connected list group. */
    private static final float CORNER_JOINT = 4f;
    /** Larger than half a view's height, so it renders as a pill. */
    private static final float CORNER_FULL = 200f;
    /** Gap between the rows of a connected group. */
    private static final int ROW_GAP_DP = 3;

    private Settings() {}

    /** One launch counted per process, however often the tab bar is rebuilt. */
    private static boolean sLaunchNoted;

    /**
     * Re-explain the rows of the page on screen: a toggle can make another row
     * have no effect (hiding the feed voids the feed's finer settings). Filled by
     * {@link #addRow}, emptied when the page changes.
     */
    private static final List<Runnable> sRowNotes = new ArrayList<>();

    /**
     * Install the Feurstagram entry points off the bottom tab bar: the long-press
     * settings gesture, the UI hiders, and the launch update check. The tab bar is
     * just a stable handle into the window's view tree.
     */
    public static void installHomeTabWatcher(ViewGroup tabBar) {
        if (tabBar == null) return;
        Health.seen(Health.Hook.SETTINGS_ENTRY);
        Activities.track(tabBar.getContext());
        Grayscale.install(tabBar.getContext());
        Hiders.installCommentButtonHider();
        tabBar.getViewTreeObserver().addOnGlobalLayoutListener(new HomeTabWatcher(tabBar));
        Hiders.installAll(tabBar);
        Context activity = getActivityContext(tabBar);
        Health.noteInstagramVersion(activity);
        if (!sLaunchNoted) {
            sLaunchNoted = true;
            Focus.noteLaunch();
        }
        // The follow card comes first after an install or update; "What's new"
        // waits until it is dismissed.
        FollowPrompt.maybeShow(activity, () -> UpdateChecker.checkWhatsNew(activity));
        UpdateChecker.check(activity);
    }

    /**
     * The live Activity hosting {@code view}, found by window token when the view's
     * own context is not it (pre-inflated layouts, a view kept across an Activity
     * re-creation). Falls back to the view's context when no Activity is alive.
     */
    public static Context getActivityContext(View view) {
        if (view == null) return null;
        Activity activity = Activities.forView(view);
        return activity != null ? activity : view.getContext();
    }

    /** How far the settings page rises while it opens. */
    private static final int OPEN_RISE_DP = 32;
    /** Length of the settings page's opening animation. */
    private static final long OPEN_DURATION_MS = 280L;

    /** The settings window currently up, so a second tap does not stack another. */
    private static WeakReference<SettingsDialog> sOpenDialog = new WeakReference<>(null);
    /** Set while an opening waits for its Activity's window. */
    private static boolean sOpening;
    /** How many frames an opening may wait for the Activity's window. */
    private static final int OPEN_ATTEMPTS = 20;

    public static void show(Context context) {
        if (context == null || sOpening) return;
        SettingsDialog current = sOpenDialog.get();
        if (current != null && current.isShowing()) return;
        show(context, 0);
    }

    /**
     * Open the settings over a live Activity. A dialog needs that Activity's
     * window token, which is missing while the Activity is being (re)created, so
     * the opening waits a few frames for it instead of failing ("Feurstagram
     * settings unavailable here").
     */
    private static void show(Context context, int attempt) {
        Activity activity = Activities.forContext(context);
        if (activity == null) {
            sOpening = false;
            unavailable(context, null);
            return;
        }
        if (!Activities.hasWindow(activity)) {
            if (attempt >= OPEN_ATTEMPTS) {
                sOpening = false;
                unavailable(activity, null);
                return;
            }
            sOpening = true;
            new android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed(() -> show(context, attempt + 1), 50L);
            return;
        }
        sOpening = false;
        SettingsDialog dialog = null;
        try {
            dialog = new SettingsDialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            View content = buildContent(activity, dialog);
            dialog.page = content;
            dialog.setContentView(content);

            // Opening animation: the page rises and fades in over Instagram. The window
            // itself stays transparent (the page paints its own background), so what is
            // behind shows through until the page has settled.
            content.setAlpha(0f);
            content.setTranslationY(dp(activity, OPEN_RISE_DP));
            dialog.setOnShowListener(d -> content.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(OPEN_DURATION_MS)
                    .setInterpolator(new DecelerateInterpolator(2f))
                    .start());

            // Intercept Back (incl. predictive-back gesture) to restart on change.
            dialog.setOnCancelListener(d -> {
                if (Config.isRestartPending()) {
                    CacheCleaner.clearAndRestart(activity);
                }
            });

            styleWindow(dialog, Color.TRANSPARENT, 0f);
            dialog.show();
            sOpenDialog = new WeakReference<>(dialog);
        } catch (Throwable t) {
            if (dialog != null) {
                try { dialog.dismiss(); } catch (Throwable ignored) { /* never shown */ }
            }
            unavailable(activity, t);
        }
    }

    private static void unavailable(Context context, Throwable cause) {
        android.util.Log.w("Feurstagram", "settings could not open", cause);
        Context target = context != null ? context : Config.getAppContext();
        if (target != null) {
            Toast.makeText(target.getApplicationContext(), "Feurstagram settings unavailable here",
                    Toast.LENGTH_LONG).show();
        }
    }

    // --- Window plumbing ------------------------------------------------------

    /**
     * Make a dialog window fill the screen edge to edge with light system-bar
     * icons, so the content underneath can pad itself against the bars and the
     * cutout. Every Feurstagram dialog goes through here.
     *
     * @param background window background colour, or 0 for a transparent scrim
     * @param dim        how much to darken what is behind (0 for the full-screen page)
     */
    public static void styleWindow(Dialog dialog, int background, float dim) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(background));
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.setDimAmount(dim);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);

        // Draw behind the bars and let the content pad itself. Without this the
        // window may not receive insets at all, and the padding below would be
        // computed from zeros.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
        }
        window.getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        // Deprecated (and ignored) from API 35, but still what tints the bars on
        // everything older.
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        // The surface underneath is dark, so the bar icons must be light — the
        // host activity may have asked for the opposite.
        View decor = window.getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        } else {
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                    & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    /** Receives the space taken by system bars and display cutouts, in pixels. */
    public interface InsetTarget {
        void onInsets(int left, int top, int right, int bottom);
    }

    /**
     * Report the window's system-bar + cutout insets to {@code target}, now and on
     * every change (rotation, switching to three-button navigation, a foldable
     * unfolding).
     */
    public static void applyWindowInsets(View view, InsetTarget target) {
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            int left, top, right, bottom;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = bars.left;
                top = bars.top;
                right = bars.right;
                bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            target.onInsets(left, top, right, bottom);
            return insets;
        });
        view.requestApplyInsets();
    }

    /**
     * Widest a column of text and controls is allowed to get. Past this a tablet,
     * an unfolded foldable or a landscape phone gives rows so wide the label and
     * its switch end up at opposite edges of the screen.
     */
    private static final int CONTENT_MAX_WIDTH_DP = 620;

    /**
     * Pad a full-screen root against the system bars and the cutout, and keep its
     * content centred within {@code maxWidthDp}.
     *
     * The width part has to run on every layout pass rather than only when the
     * insets change: {@code requestApplyInsets()} is asynchronous, so the first
     * layout happens with no insets at all, and a root that only listened for
     * insets would keep whatever it measured then.
     */
    public static void applyPageInsets(final View root, final int sideDp, final int verticalDp,
                                       final int maxWidthDp) {
        final Context context = root.getContext();
        final int[] insets = new int[4];
        Runnable apply = () -> {
            int usable = root.getWidth() - insets[0] - insets[2];
            int extra = Math.max(0, usable - dp(context, maxWidthDp)) / 2;
            int left = dp(context, sideDp) + insets[0] + extra;
            int top = dp(context, verticalDp) + insets[1];
            int right = dp(context, sideDp) + insets[2] + extra;
            int bottom = dp(context, verticalDp) + insets[3];
            if (root.getPaddingLeft() == left && root.getPaddingTop() == top
                    && root.getPaddingRight() == right && root.getPaddingBottom() == bottom) {
                return;
            }
            root.setPadding(left, top, right, bottom);
        };
        applyWindowInsets(root, (l, t, r, b) -> {
            insets[0] = l;
            insets[1] = t;
            insets[2] = r;
            insets[3] = b;
            apply.run();
        });
        root.getViewTreeObserver().addOnGlobalLayoutListener(apply::run);
    }

    // --- The full-screen page scaffold ----------------------------------------

    /**
     * The shape every Feurstagram full-screen surface takes: a headline block, a
     * scrolling middle that absorbs whatever space is left, and an action row
     * pinned above the navigation bar. Settings and both update screens are built
     * on it, so they inset, centre and shrink identically.
     */
    public static final class Page {
        public final LinearLayout root;
        public final LinearLayout header;
        public final ScrollView scroll;
        public final LinearLayout content;
        public final LinearLayout actions;

        Page(LinearLayout root, LinearLayout header, ScrollView scroll,
             LinearLayout content, LinearLayout actions) {
            this.root = root;
            this.header = header;
            this.scroll = scroll;
            this.content = content;
            this.actions = actions;
        }

        /** Add a pill that shares the action row equally with its siblings. */
        public Button addAction(Button button) {
            Context context = actions.getContext();
            if (actions.getChildCount() > 0) {
                View spacer = new View(context);
                actions.addView(spacer, new LinearLayout.LayoutParams(dp(context, 8), 1));
            }
            actions.addView(button, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return button;
        }
    }

    public static Page newPage(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE);
        applyPageInsets(root, 20, 12, CONTENT_MAX_WIDTH_DP);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(context, 4), dp(context, 12), dp(context, 4), dp(context, 4));
        root.addView(header);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        // The fading edge is drawn inside the scroller's padding, so bottom
        // padding here would leave a band of unfaded rows under the fade. The
        // breathing room goes on the content instead, keeping the fade flush
        // with the scroller's edge, right above the action row.
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(context, 28));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(context, 12));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.setMargins(0, dp(context, 12), 0, 0);
        root.addView(actions, actionsLp);

        return new Page(root, header, scroll, content, actions);
    }

    /** Headline plus supporting line, in a page's header block. */
    public static void addPageTitle(Page page, String titleText, String subtitleText) {
        Context context = page.root.getContext();
        TextView title = new TextView(context);
        title.setText(titleText);
        headline(title);
        page.header.addView(title);

        if (subtitleText != null) {
            TextView subtitle = new TextView(context);
            subtitle.setText(subtitleText);
            body(subtitle);
            subtitle.setPadding(0, dp(context, 6), 0, 0);
            page.header.addView(subtitle);
        }
    }

    /** A full-screen page dialog, styled and edge-to-edge. */
    public static Dialog newPageDialog(Context context, View content) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_Material_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);
        styleWindow(dialog, SURFACE, 0f);
        return dialog;
    }

    // --- The settings page ----------------------------------------------------

    /**
     * The settings window. Its pages share one dialog: Back on a section page
     * returns to the overview instead of closing settings. The platform routes
     * both the Back key and the predictive-back gesture through onBackPressed.
     */
    private static final class SettingsDialog extends Dialog {
        /** Set while a section page is open. */
        Runnable onBack;
        View page;
        private boolean closing;

        SettingsDialog(Context context) {
            super(context, android.R.style.Theme_Material_NoActionBar);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onBackPressed() {
            if (onBack != null) {
                onBack.run();
                return;
            }
            cancel();
        }

        @Override
        public void cancel() {
            if (closing) return;
            // Back drops the drafts. The restart listener still fires for what was
            // written on the spot (a preset, the landing page, a profile), which
            // is why those mark the restart themselves and the toggles do not.
            Config.clearPendingChanges();
            if (page == null || !isShowing() || !ValueAnimator.areAnimatorsEnabled()) {
                super.cancel();
                return;
            }
            closing = true;
            page.animate().cancel();
            page.animate().alpha(0f).translationY(dp(getContext(), OPEN_RISE_DP))
                    .setDuration(200L)
                    .setInterpolator(new AccelerateInterpolator(1.5f))
                    .withEndAction(this::finishCancel).start();
        }

        private void finishCancel() {
            super.cancel();
        }
    }

    /** Fills a section page's column. */
    private interface SectionBuilder {
        void build(Context context, LinearLayout column);
    }

    /** How far a page slides while it is swapped in. */
    private static final int PAGE_SLIDE_DP = 24;
    /** Length of the page swap. */
    private static final long PAGE_SWAP_MS = 180L;

    /**
     * The settings pages: an overview of sections, each opening its own page in
     * the same window. Header, scroller and the pinned action row are shared;
     * only the title, the back arrow and the column's rows change.
     */
    private static final class Pages {
        final Context context;
        final SettingsDialog dialog;
        final boolean hardcore;
        final View back;
        final TextView title;
        final TextView subtitle;
        final ScrollView scroll;
        final LinearLayout column;

        Pages(Context context, SettingsDialog dialog, boolean hardcore, View back, TextView title,
              TextView subtitle, ScrollView scroll, LinearLayout column) {
            this.context = context;
            this.dialog = dialog;
            this.hardcore = hardcore;
            this.back = back;
            this.title = title;
            this.subtitle = subtitle;
            this.scroll = scroll;
            this.column = column;
        }

        void showOverview(boolean animate) {
            dialog.onBack = null;
            back.setVisibility(View.GONE);
            title.setText("Feurstagram");
            subtitle.setText(hardcore
                    ? "Permanent lock is on. You can tighten blocks but not loosen them. "
                            + "Reinstall to fully unlock."
                    : "Choose what to hide. Tap Done to clear the cache and restart.");
            swap(animate, -1, () -> buildOverview(context, column, this));
        }

        void open(String name, String support, SectionBuilder builder) {
            dialog.onBack = () -> showOverview(true);
            back.setVisibility(View.VISIBLE);
            title.setText(name);
            subtitle.setText(support);
            swap(true, 1, () -> builder.build(context, column));
        }

        /** Rebuild the column, sliding in from the side the user is heading to. */
        private void swap(boolean animate, int direction, Runnable fill) {
            column.removeAllViews();
            sRowNotes.clear();
            fill.run();
            scroll.scrollTo(0, 0);
            if (!animate) return;
            column.setAlpha(0f);
            column.setTranslationX(direction * dp(context, PAGE_SLIDE_DP));
            column.animate().alpha(1f).translationX(0f).setDuration(PAGE_SWAP_MS)
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
        }
    }

    private static View buildContent(Context context, SettingsDialog dialog) {
        // A fresh settings session must reflect the app state, not the last draft
        // that was toggled but never confirmed.
        Config.clearPendingChanges();
        Config.resetRestartFlag();
        Config.captureBaseline();
        boolean hardcore = Config.isHardcoreMode();

        final LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE);
        applyPageInsets(root, 20, 12, CONTENT_MAX_WIDTH_DP);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(context, 4), dp(context, 12), dp(context, 4), dp(context, 4));
        root.addView(header);

        // Back arrow above the title, aligned with it: the 48dp touch target
        // reaches 12dp past the column's edge, as an M3 top app bar's does.
        ImageView back = new ImageView(context);
        back.setImageDrawable(igIcon(context, ON_SURFACE, "instagram_arrow_left_pano_outline_24",
                "instagram_arrow_left_outline_24"));
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setContentDescription("Back");
        back.setBackground(ripple(RIPPLE, oval(Color.TRANSPARENT)));
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48));
        backLp.setMargins(-dp(context, 12), 0, 0, dp(context, 4));
        header.addView(back, backLp);

        TextView title = new TextView(context);
        headline(title);
        markHeading(title);
        header.addView(title);

        TextView subtitle = new TextView(context);
        body(subtitle);
        subtitle.setPadding(0, dp(context, 6), 0, 0);
        header.addView(subtitle);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        // The fading edge is drawn inside the scroller's padding, so bottom
        // padding here would leave a band of unfaded rows under the fade. The
        // breathing room goes on the content instead, keeping the fade flush
        // with the scroller's edge, right above the action row.
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(context, 28));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, 0, 0, dp(context, 12));
        scroll.addView(column);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Pages pages = new Pages(context, dialog, hardcore, back, title, subtitle, scroll, column);
        back.setOnClickListener(v -> pages.showOverview(true));
        pages.showOverview(false);

        // Pinned action bar, on every page, so Done is always one tap away. Two
        // equal pills rather than end-aligned buttons: it cannot overflow, however
        // narrow the screen or long the label.
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.setMargins(0, dp(context, 12), 0, 0);
        root.addView(actions, actionsLp);

        Button lock = makeButton(context, "Permanent lock", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        lock.setOnClickListener(v -> {
            // Drafts must not outlive the page: write them, so the lock freezes
            // what the user just chose and the hiders stop previewing a draft.
            Config.applyPendingChanges();
            dialog.dismiss();
            confirmHardcore(context);
        });
        if (hardcore) {
            lock.setEnabled(false);
            lock.setAlpha(0.38f);
        }
        actions.addView(lock, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View spacer = new View(context);
        actions.addView(spacer, new LinearLayout.LayoutParams(dp(context, 8), 1));

        Button done = makeButton(context, "Done", PRIMARY, ON_PRIMARY, true);
        done.setOnClickListener(v -> {
            // Say what is about to be written before the restart; Back on the
            // card keeps the page and its drafts as they are.
            List<String> changes = Config.describePendingChanges();
            if (changes.isEmpty()) {
                dialog.dismiss();
                onDone(context);
                return;
            }
            StringBuilder text = new StringBuilder();
            for (String change : changes) text.append("• ").append(change).append('\n');
            text.append("\nInstagram clears its cache and restarts to apply ")
                    .append(changes.size() == 1 ? "it." : "them.");
            showCard(context, changes.size() == 1 ? "Apply this change?" : "Apply " + changes.size() + " changes?",
                    text.toString(), null, "Apply and restart", () -> {
                        dialog.dismiss();
                        onDone(context);
                    }, "Keep editing", null);
        });
        actions.addView(done, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        return root;
    }

    // --- The overview and its sections -----------------------------------------

    /** The "Blocked surfaces" page, by where each surface lives. */
    private static final String[][] SURFACE_GROUPS = {
            {"Feed", "block_feed", "block_suggested_feed", "block_ads_feed"},
            {"Stories", "block_stories", "block_suggested_stories"},
            {"Reels and Explore", "block_reels", "block_friends_lane", "block_explore"},
            {"Messages", "block_notes", "block_instants"},
            {"Profile", "block_threads_button"},
            {"Everywhere else", "block_suggested", "block_ads", "block_promotions", "block_comments",
                    "block_notifications"},
    };

    private static int surfaceCount() {
        int count = 0;
        for (String[] group : SURFACE_GROUPS) count += group.length - 1;
        return count;
    }

    /**
     * The overview: what is in force right now when something is (focus, the
     * lock, compatibility problems), then one connected group per system
     * Feurstagram touches. Each row's summary is the section's current state.
     */
    private static void buildOverview(Context context, LinearLayout column, Pages pages) {
        LinearLayout status = addSection(context, column, "Status");
        // First of all: the update the profile button's red dot announces, so a tap
        // on that dot lands on this row.
        if (UpdateChecker.isUpdating() || UpdateChecker.hasPendingUpdate()) {
            addUpdateRow(context, status);
        }
        if (Focus.isActive()) {
            addSectionRow(context, status, "clock", "Focus is on", Focus.untilLabel() + ", can't be stopped early",
                    () -> openFocus(pages));
        }
        if (Focus.isPaused()) {
            addSectionRow(context, status, "clock", "Filters paused",
                    Focus.pauseLabel() + ", tap to turn them back on sooner", () -> openFocus(pages));
        }
        if (Config.isHardcoreMode()) {
            addSectionRow(context, status, "lock", "Permanent lock is on", frozenSummary(),
                    () -> showCard(context, "Permanent lock", hardcoreExplanation(), null,
                            null, null, "Close", null));
        }
        List<Health.Check> checks = Health.checks(context);
        int problems = Health.problemCount(checks);
        if (problems > 0) {
            addSectionRow(context, status, "info", "Diagnostics",
                    problems + (problems == 1 ? " thing needs" : " things need") + " attention on this Instagram",
                    () -> openDiagnostics(pages));
        }
        if (status.getChildCount() == 0) {
            // Nothing to report: no empty label hanging over the groups.
            column.removeView(status);
            column.removeViewAt(column.getChildCount() - 1);
        } else {
            sealGroup(context, status);
        }

        LinearLayout content = addSection(context, column, "Content");
        int hidden = 0;
        for (String[] group : SURFACE_GROUPS) {
            for (int i = 1; i < group.length; i++) if (effective(group[i])) hidden++;
        }
        addSectionRow(context, content, "eye_off", "Blocked surfaces",
                hidden + " of " + surfaceCount() + " hidden",
                () -> pages.open("Blocked surfaces", "Hide parts of Instagram.", Settings::buildSurfaces));
        addSectionRow(context, content, "home", "Home feed", feedSummary(),
                () -> pages.open("Home feed", "How the home feed is put together.", Settings::buildFeed));
        addSectionRow(context, content, "direct", "Messages", messagesSummary(),
                () -> pages.open("Messages", "What the Direct inbox shows besides your chats.",
                        Settings::buildMessages));
        addSectionRow(context, content, "clock", "Focus", Focus.summary(), () -> openFocus(pages));
        sealGroup(context, content);

        LinearLayout layout = addSection(context, column, "Layout");
        addSectionRow(context, layout, "layout", "Navigation bar", navSummary(context),
                () -> pages.open("Navigation bar", "Choose the icons on the bottom bar.", Settings::buildNav));
        addSectionRow(context, layout, "flag", "Landing page", landingLabel(Config.getLandingPage()),
                () -> pages.open("Landing page", "Where Instagram opens on a cold start.",
                        Settings::buildLanding));
        addSectionRow(context, layout, "sliders", "Presets", presetsSummary(), () -> openPresets(pages));
        sealGroup(context, layout);

        LinearLayout app = addSection(context, column, "App");
        addSectionRow(context, app, "lock", "Privacy", privacySummary(),
                () -> pages.open("Privacy", "Cut Instagram's analytics and tracking traffic.",
                        Settings::buildPrivacy));
        addSectionRow(context, app, "moon", "Display and popups", displaySummary(),
                () -> pages.open("Display and popups", "How Instagram looks and talks to you.",
                        Settings::buildDisplay));
        addSectionRow(context, app, "share", "Backup", "Export or import all settings",
                () -> pages.open("Backup", "Move your settings to another phone, or keep a copy.",
                        (ctx, col) -> buildBackup(ctx, col, pages)));
        addSectionRow(context, app, "download", "Updates",
                "Version " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME + ", "
                        + (Config.isAutoUpdateEnabled() ? "automatic check on" : "automatic check off"),
                () -> pages.open("Updates", "Keep Feurstagram current.", Settings::buildUpdates));
        addSectionRow(context, app, "info", "Diagnostics",
                "Instagram " + Health.status(Health.instagramVersion(context)).label.toLowerCase(java.util.Locale.ROOT)
                        + ", " + (problems == 0 ? "no problem detected" : problems + " to check"),
                () -> openDiagnostics(pages));
        sealGroup(context, app);
    }

    /** What the app applies for a toggle: focus first, then the configured value. */
    private static boolean effective(String key) {
        return Focus.forces(key) || Config.getConfigured(key);
    }

    private static String feedSummary() {
        if (Config.isFeedBlocked()) return "Hidden";
        return Config.isFollowingFeedOnly() ? "Following only" : "Recommended";
    }

    private static String messagesSummary() {
        if (!Config.isStoriesInMessagesShown()) return "Chats only";
        return Config.isStoriesBlocked() ? "Stories tray on, but Stories are blocked" : "Stories tray on";
    }

    private static String presetsSummary() {
        String mode = Config.getDefaultMode();
        if (!"custom".equals(mode)) return defaultModeLabel(mode);
        String profile = detectInterfaceProfile();
        if (!"custom".equals(profile)) return Config.interfaceProfileTitle(profile) + " (assistant)";
        int saved = Presets.userPresets().size();
        return saved == 0 ? "Custom composition" : "Custom composition, " + saved + " saved";
    }

    private static final String[] GHOST_KEYS = {"ghost_dm_seen", "ghost_typing", "ghost_story_views"};

    private static String privacySummary() {
        String level;
        if (Config.isStrictPrivacyModeEnabled()) level = "Level 3 of 3: very strict";
        else level = Config.isPrivacyModeEnabled() ? "Level 2 of 3: privacy mode" : "Level 1 of 3: Instagram's own requests";
        int ghost = 0;
        for (String key : GHOST_KEYS) {
            if (Config.getConfigured(key)) ghost++;
        }
        return ghost == 0 ? level : level + ", ghost mode " + ghost + " of 3";
    }

    private static void buildSurfaces(Context context, LinearLayout column) {
        for (String[] group : SURFACE_GROUPS) {
            LinearLayout rows = addSection(context, column, group[0]);
            for (int i = 1; i < group.length; i++) {
                addRow(context, rows, Registry.label(group[i]), group[i], effective(group[i]));
            }
            sealGroup(context, rows);
        }
    }

    // --- Focus ------------------------------------------------------------------

    private static void openFocus(Pages pages) {
        pages.open("Focus", "Hide more for a while. Once focus runs, it can't be stopped early.",
                (ctx, col) -> buildFocus(ctx, col, pages));
    }

    private static String focusSurfacesLabel() {
        StringBuilder out = new StringBuilder();
        for (String key : Focus.profile()) {
            if (out.length() > 0) out.append(", ");
            out.append(Registry.label(key));
        }
        return out.toString();
    }

    private static void buildFocus(Context context, LinearLayout column, Pages pages) {
        boolean active = Focus.isActive();

        TextView state = new TextView(context);
        body(state);
        state.setText(active
                ? "Focus is on " + Focus.untilLabel() + ". It hides: " + focusSurfacesLabel()
                        + ". You can make it longer, not shorter."
                : "Focus is off. While it runs it hides: " + focusSurfacesLabel()
                        + ", on top of your own settings.");
        state.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), 0);
        column.addView(state);

        // A running pause is what the user came for: first. Otherwise it is last.
        boolean paused = Focus.isPaused();
        if (paused) buildPause(context, column, pages);

        LinearLayout start = addSection(context, column, active ? "Extend the session" : "Start a session");
        for (int minutes : Focus.SESSION_MINUTES) {
            String label = duration(minutes);
            LinearLayout row = makeRow(context, start, label, null);
            row.setOnClickListener(v -> showCard(context,
                    (active ? "Extend focus by " : "Focus for ") + label + "?",
                    "Hidden until the session ends: " + focusSurfacesLabel() + ".\n\n"
                            + "It can't be stopped or shortened once it starts. "
                            + "Instagram restarts to apply it everywhere.",
                    null, active ? "Extend" : "Start focus", () -> {
                        Focus.startSession(minutes);
                        Health.record((active ? "Focus extended by " : "Focus started for ") + label);
                        Config.setNeedsRestart();
                        pages.dialog.dismiss();
                        onDone(context);
                    }, "Cancel", null));
        }
        sealGroup(context, start);

        LinearLayout schedule = addSection(context, column, "Schedule");
        List<Focus.Window> windows = Focus.windows();
        for (int i = 0; i < windows.size(); i++) {
            final int index = i;
            Focus.Window window = windows.get(i);
            LinearLayout row = makeRow(context, schedule, window.describe(),
                    active ? "Can't be removed while focus is on" : "Tap to remove");
            if (active) {
                row.setAlpha(0.6f);
                row.setOnClickListener(v -> toast(context, "Focus is on: the schedule can be changed once it ends."));
            } else {
                row.setOnClickListener(v -> showCard(context, "Remove this window?", window.describe(), null,
                        "Remove", () -> {
                            if (Focus.removeWindow(index)) Health.record("Focus window removed: " + window.describe());
                            openFocus(pages);
                        }, "Cancel", null));
            }
        }
        // A window around the hour Instagram is opened most, once that habit is clear.
        Focus.Window suggested = active || windows.size() >= Focus.MAX_WINDOWS ? null : Focus.suggestedWindow();
        if (suggested != null) {
            LinearLayout row = makeRow(context, schedule, "Suggested: " + suggested.describe(),
                    "You often open Instagram around " + Focus.clock(suggested.start) + ". Tap to add it.");
            row.setOnClickListener(v -> showCard(context, "Add this window?",
                    suggested.describe() + "\n\nFocus then hides: " + focusSurfacesLabel() + ".", null, "Add", () -> {
                        if (Focus.addWindow(suggested)) Health.record("Focus window added: " + suggested.describe());
                        openFocus(pages);
                    }, "Cancel", null));
        }
        if (windows.size() < Focus.MAX_WINDOWS) {
            LinearLayout add = makeRow(context, schedule, "Add a window",
                    active ? "Available once focus ends" : "Repeat focus every week, e.g. weekdays 09:00–18:00");
            if (active) {
                add.setAlpha(0.6f);
                add.setOnClickListener(v -> toast(context, "Focus is on: the schedule can be changed once it ends."));
            } else {
                add.setOnClickListener(v -> pickWindow(context, pages));
            }
        }
        sealGroup(context, schedule);

        LinearLayout hides = addSection(context, column, "What focus hides");
        java.util.Set<String> profile = Focus.profile();
        for (String key : Focus.SURFACES) {
            LinearLayout row = makeRow(context, hides, Registry.label(key), null);
            ExpressiveSwitch toggle = new ExpressiveSwitch(context);
            toggle.setChecked(profile.contains(key));
            toggle.setContentDescription(Registry.label(key));
            row.addView(toggle);
            describeAsControl(row, toggle, android.widget.Switch.class);
            if (active) {
                toggle.setEnabled(false);
                row.setAlpha(0.6f);
                row.setOnClickListener(v -> toast(context, "Focus is on: what it hides can't change until it ends."));
                continue;
            }
            toggle.setOnCheckedChangeListener((btn, checked) -> {
                java.util.Set<String> next = Focus.profile();
                if (checked) next.add(key); else next.remove(key);
                if (!Focus.setProfile(next)) {
                    btn.setChecked(!checked);
                    toast(context, "Focus has to hide at least one thing.");
                }
            });
            row.setOnClickListener(v -> toggle.toggle());
        }
        sealGroup(context, hides);

        if (!paused) buildPause(context, column, pages);
    }

    private static String duration(int minutes) {
        return minutes < 60 ? minutes + " minutes" : (minutes / 60) + (minutes == 60 ? " hour" : " hours");
    }

    /**
     * Pause: the user's own blocks step aside for a while and come back on
     * their own. Not offered under the permanent lock, which refuses loosening.
     */
    private static void buildPause(Context context, LinearLayout column, Pages pages) {
        if (Config.isHardcoreMode()) return;
        LinearLayout pause = addSection(context, column, "Pause your filters");
        if (Focus.isPaused()) {
            LinearLayout row = makeRow(context, pause, "Paused " + Focus.pauseLabel(),
                    "Tap to turn your filters back on now");
            row.setOnClickListener(v -> showCard(context, "Turn your filters back on?",
                    "Everything you hide is hidden again. Instagram restarts to apply it.", null,
                    "Turn back on", () -> {
                        Focus.stopPause();
                        Health.record("Pause ended early");
                        Config.setNeedsRestart();
                        pages.dialog.dismiss();
                        onDone(context);
                    }, "Cancel", null));
        } else {
            LinearLayout row = makeRow(context, pause, "Pause for a while",
                    "Show what you hide for 15 minutes to an hour, without changing your settings"
                            + (Focus.isActive() ? ". Focus still hides its part." : "."));
            row.setOnClickListener(v -> pickPause(context, pages));
        }
        sealGroup(context, pause);
    }

    private static void pickPause(Context context, Pages pages) {
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] card = new Dialog[1];
        for (int minutes : Focus.PAUSE_MINUTES) {
            String label = duration(minutes);
            LinearLayout row = makeRow(context, list, label, null);
            row.setOnClickListener(v -> {
                if (card[0] != null) card[0].dismiss();
                if (!Focus.startPause(minutes)) {
                    toast(context, "The permanent lock doesn't allow a pause.");
                    return;
                }
                Health.record("Filters paused for " + label);
                Config.setNeedsRestart();
                pages.dialog.dismiss();
                onDone(context);
            });
        }
        sealGroup(context, list);
        card[0] = showCard(context, "Pause your filters for…",
                "What you hide comes back by itself when the pause ends, or sooner from this page. "
                        + "Instagram restarts to apply it.", list, null, null, "Cancel", null);
    }

    /** Days, then start, then end: three small steps, each one a native picker. */
    private static void pickWindow(Context context, Pages pages) {
        String[] labels = {"Every day", "Weekdays", "Weekend"};
        int[] masks = {Focus.EVERY_DAY, Focus.WEEKDAYS, Focus.WEEKEND};
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] card = new Dialog[1];
        // The common case in one tap: no time pickers.
        Focus.Window work = new Focus.Window(Focus.WEEKDAYS, 9 * 60, 18 * 60);
        LinearLayout workRow = makeRow(context, list, "Work hours", work.describe());
        workRow.setOnClickListener(v -> {
            if (card[0] != null) card[0].dismiss();
            addWindow(context, work);
            openFocus(pages);
        });
        for (int i = 0; i < labels.length; i++) {
            final int mask = masks[i];
            LinearLayout row = makeRow(context, list, labels[i], null);
            row.setOnClickListener(v -> {
                if (card[0] != null) card[0].dismiss();
                pickTime(context, "Focus starts at", 9 * 60, startMinute ->
                        pickTime(context, "Focus ends at", 18 * 60, endMinute -> {
                            addWindow(context, new Focus.Window(mask, startMinute, endMinute));
                            openFocus(pages);
                        }));
            });
        }
        sealGroup(context, list);
        card[0] = showCard(context, "Which days?", null, list, null, null, "Cancel", null);
    }

    private static void addWindow(Context context, Focus.Window window) {
        if (Focus.addWindow(window)) {
            Health.record("Focus window added: " + window.describe());
        } else {
            toast(context, Focus.isActive() ? "Focus is on: the schedule can be changed once it ends."
                    : "Up to " + Focus.MAX_WINDOWS + " windows: remove one first.");
        }
    }

    private interface MinutePicked {
        void picked(int minute);
    }

    private static void pickTime(Context context, String title, int initial, MinutePicked then) {
        try {
            android.app.TimePickerDialog picker = new android.app.TimePickerDialog(context,
                    android.R.style.Theme_DeviceDefault_Dialog_Alert,
                    (view, hour, minute) -> then.picked(hour * 60 + minute),
                    initial / 60, initial % 60, android.text.format.DateFormat.is24HourFormat(context));
            picker.setTitle(title);
            picker.show();
        } catch (Throwable t) {
            toast(context, "Time picker unavailable here");
        }
    }

    // --- Presets ----------------------------------------------------------------

    private static void openPresets(Pages pages) {
        pages.open("Presets", "Apply a whole set of settings at once, or save your own.",
                (ctx, col) -> buildPresets(ctx, col, pages));
    }

    /** Preview then apply a set of settings; the lock's refusals are reported. */
    private static void previewAndApply(Context context, Pages pages, String name, Map<String, Object> values) {
        List<String> changes = Presets.diff(values);
        if (changes.isEmpty()) {
            toast(context, name + " is already what you have.");
            return;
        }
        StringBuilder text = new StringBuilder();
        for (String change : changes) text.append("• ").append(change).append('\n');
        text.append("\nInstagram restarts when you tap Done.");
        showCard(context, "Apply " + name + "?", text.toString().trim(), null, "Apply", () -> {
            Presets.Outcome outcome = Presets.apply(values);
            Health.record("Preset " + name + " applied" + (outcome.refusedByLock.isEmpty() ? ""
                    : ". Refused by the permanent lock: " + android.text.TextUtils.join(", ", outcome.refusedByLock)));
            if (!outcome.refusedByLock.isEmpty()) {
                toast(context, outcome.refusedByLock.size() + " setting(s) kept hidden by the permanent lock: "
                        + android.text.TextUtils.join(", ", outcome.refusedByLock));
            } else {
                toast(context, name + " applied. Tap Done to restart Instagram.");
            }
            openPresets(pages);
        }, "Cancel", null);
    }

    private static void buildPresets(Context context, LinearLayout column, Pages pages) {
        LinearLayout ready = addSection(context, column, "Ready-made");
        for (Presets.Preset preset : Presets.builtIns()) {
            LinearLayout row = makeRow(context, ready, preset.name, preset.summary);
            row.setOnClickListener(v -> previewAndApply(context, pages, preset.name, preset.values));
        }
        sealGroup(context, ready);

        LinearLayout mine = addSection(context, column, "My presets");
        for (Presets.Preset preset : Presets.userPresets()) {
            LinearLayout row = makeRow(context, mine, preset.name,
                    Presets.diff(preset.values).isEmpty() ? "Current settings" : "Tap to apply or delete");
            row.setOnClickListener(v -> {
                // Delete sits apart from the card's actions: Back or a tap outside
                // must only ever close the card.
                Button delete = makeButton(context, "Delete this preset", 0, ON_SURFACE, false);
                delete.setBackground(outlined(context, OUTLINE_VARIANT));
                final Dialog[] card = new Dialog[1];
                delete.setOnClickListener(d -> {
                    if (card[0] != null) card[0].dismiss();
                    showCard(context, "Delete " + preset.name + "?", "Your current settings don't change.",
                            null, "Delete", () -> {
                                Presets.deleteUserPreset(preset.name);
                                openPresets(pages);
                            }, "Cancel", null);
                });
                // Sharing sends this one preset: imported elsewhere, it lands in
                // My presets without being applied.
                Button share = makeButton(context, "Share this preset", 0, ON_SURFACE, false);
                share.setBackground(outlined(context, OUTLINE_VARIANT));
                share.setOnClickListener(d -> shareText(context, "Feurstagram preset: " + preset.name,
                        Presets.exportPreset(preset)));
                LinearLayout extra = new LinearLayout(context);
                extra.setOrientation(LinearLayout.VERTICAL);
                extra.addView(share);
                extra.addView(delete, stackedButtonParams(context, 8));
                card[0] = showCard(context, preset.name, "Review what it changes before applying it.", extra,
                        "Review", () -> previewAndApply(context, pages, preset.name, preset.values),
                        "Close", null);
            });
        }
        LinearLayout save = makeRow(context, mine, "Save current settings as a preset",
                "Up to " + Presets.MAX_USER_PRESETS + "; a preset of the same name is replaced");
        save.setOnClickListener(v -> askPresetName(context, pages));
        sealGroup(context, mine);

        LinearLayout mode = addSection(context, column, "Preset bars");
        buildDefaultModeOptions(context, mode);
        sealGroup(context, mode);

        LinearLayout assistant = addSection(context, column, "Assistant");
        addSectionRow(context, assistant, "sliders", "Interface assistant",
                Config.interfaceProfileSummary(detectInterfaceProfile()),
                () -> pages.open("Interface setup", "Answer a few questions and accept or refuse the suggested settings.",
                        (ctx, col) -> buildInterfaceSetup(ctx, col, pages)));
        sealGroup(context, assistant);
    }

    private static void askPresetName(Context context, Pages pages) {
        android.widget.EditText name = textField(context, "Preset name", false);
        showCard(context, "Save as a preset", "Saves every setting as it is now, pending changes included.",
                name, "Save", () -> {
                    if (Presets.saveUserPreset(name.getText().toString())) {
                        toast(context, "Preset saved");
                        openPresets(pages);
                    } else {
                        toast(context, name.getText().toString().trim().isEmpty()
                                ? "Give the preset a name" : "Too many presets: delete one first");
                    }
                }, "Cancel", null);
    }

    // --- Backup -----------------------------------------------------------------

    private static void buildBackup(Context context, LinearLayout column, Pages pages) {
        LinearLayout export = addSection(context, column, "Export");
        LinearLayout copy = makeRow(context, export, "Copy settings",
                "All settings, focus schedule and saved presets, as text");
        copy.setOnClickListener(v -> {
            copyText(context, "Feurstagram settings", Presets.export());
            toast(context, "Settings copied");
        });
        LinearLayout share = makeRow(context, export, "Share settings", "Send them to a note, a chat or a file");
        share.setOnClickListener(v -> shareText(context, "Feurstagram settings", Presets.export()));
        sealGroup(context, export);

        addSectionLabel(context, column, "Import");
        android.widget.EditText input = textField(context, "Paste an export here", true);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        column.addView(input, inputLp);

        Button paste = makeButton(context, "Paste from clipboard", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        paste.setOnClickListener(v -> {
            String text = readClipboard(context);
            if (text == null) {
                toast(context, "The clipboard is empty");
            } else {
                input.setText(text);
            }
        });
        column.addView(paste, stackedButtonParams(context, 12));

        Button preview = makeButton(context, "Review and import", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        preview.setOnClickListener(v -> {
            Presets.Import data;
            try {
                data = Presets.parseImport(input.getText().toString());
            } catch (Presets.ImportException e) {
                showCard(context, "Can't import", e.getMessage(), null, null, null, "Close", null);
                return;
            }
            List<String> changes = Presets.diff(data.values);
            StringBuilder text = new StringBuilder();
            for (String change : changes) text.append("• ").append(change).append('\n');
            if (changes.isEmpty() && !data.values.isEmpty()) text.append("Your settings already match this export.\n");
            if (!data.focusWindows.isEmpty() || !data.focusProfile.isEmpty()) {
                text.append("• Focus: what it hides and its schedule\n");
            }
            if (!data.presets.isEmpty()) {
                text.append("• ").append(data.presets.size())
                        .append(" preset(s) added to My presets, not applied\n");
            }
            text.append("\nThe permanent lock and a running focus still apply.");
            showCard(context, "Import these settings?", text.toString(), null, "Import", () -> {
                Presets.Outcome outcome = Presets.applyImport(data);
                Health.record("Settings imported" + (outcome.refusedByLock.isEmpty() ? ""
                        : ". Refused: " + android.text.TextUtils.join(", ", outcome.refusedByLock)));
                Config.setNeedsRestart();
                toast(context, outcome.refusedByLock.isEmpty()
                        ? "Imported. Tap Done to restart Instagram."
                        : "Imported, except: " + android.text.TextUtils.join(", ", outcome.refusedByLock));
                pages.showOverview(true);
            }, "Cancel", null);
        });
        column.addView(preview, stackedButtonParams(context, 12));
    }

    // --- Diagnostics ------------------------------------------------------------

    private static void openDiagnostics(Pages pages) {
        pages.open("Diagnostics", "What works on this Instagram build, checked live, and what you changed.",
                (ctx, col) -> buildDiagnostics(ctx, col, pages));
    }

    private static void buildDiagnostics(Context context, LinearLayout column, Pages pages) {
        LinearLayout about = addSection(context, column, "This build");
        String instagram = Health.instagramVersion(context);
        makeRow(context, about, "Feurstagram " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME,
                "Build " + BuildConfig.GIT_COMMIT + ", " + BuildConfig.COMMIT_DATE);
        Health.Status status = Health.status(instagram);
        makeRow(context, about, "Instagram " + (instagram == null ? "unknown" : instagram),
                status == Health.Status.TESTED ? "Tested with this release"
                        : status == Health.Status.PARTIAL ? "Partially compatible: tested, some features off"
                        : "Not tested with this release (tested: "
                                + BuildConfig.TESTED_INSTAGRAM.replace(",", ", ") + ")");
        sealGroup(context, about);

        List<Health.Check> checks = Health.checks(context);
        String[] titles = {"Problems", "Working", "Not used yet"};
        for (int pass = 0; pass < 3; pass++) {
            LinearLayout group = null;
            for (Health.Check check : checks) {
                boolean match = pass == 0 ? (check.level == Health.Level.WARNING || check.level == Health.Level.ERROR)
                        : pass == 1 ? check.level == Health.Level.OK : check.level == Health.Level.INFO;
                if (!match) continue;
                if (group == null) group = addSection(context, column, titles[pass]);
                makeRow(context, group, check.label,
                        check.fix == null ? check.detail : check.detail + "\nWhat to do: " + check.fix);
            }
            if (group != null) sealGroup(context, group);
        }

        List<String> history = Health.history();
        if (!history.isEmpty()) {
            LinearLayout recent = addSection(context, column, "Recent changes");
            for (int i = 0; i < history.size() && i < 5; i++) {
                String line = history.get(i);
                int split = line.indexOf("  ");
                makeRow(context, recent, split < 0 ? line : line.substring(split + 2),
                        split < 0 ? null : line.substring(0, split));
            }
            sealGroup(context, recent);
        }

        Button copy = makeButton(context, "Copy report", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        copy.setOnClickListener(v -> {
            copyText(context, "Feurstagram diagnostics report", Health.report(context));
            toast(context, "Report copied: paste it in an issue");
        });
        column.addView(copy, stackedButtonParams(context, 16));

        // A hider switched off after errors only comes back with a fresh window,
        // so with one off the second button restarts; otherwise it rescans.
        boolean retry = Health.hasDisabled();
        Button again = makeButton(context, retry ? "Restart to retry" : "Check again",
                SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        if (retry) {
            again.setOnClickListener(v -> {
                Config.setNeedsRestart();
                pages.dialog.dismiss();
                onDone(context);
            });
        } else {
            again.setOnClickListener(v -> {
                Hiders.forgetIds();
                openDiagnostics(pages);
            });
        }
        column.addView(again, stackedButtonParams(context, 12));
    }

    // --- Small helpers for the pages above ---------------------------------------

    static void toast(Context context, String text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }

    private static android.widget.EditText textField(Context context, String hint, boolean multiline) {
        android.widget.EditText field = new android.widget.EditText(context);
        field.setHint(hint);
        field.setTextColor(ON_SURFACE);
        field.setHintTextColor(ON_SURFACE_VARIANT);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, multiline ? 13f : 16f);
        field.setBackground(roundedRect(SURFACE_CONTAINER_HIGH, 16f, context));
        int pad = dp(context, 16);
        field.setPadding(pad, pad, pad, pad);
        if (multiline) {
            field.setMinLines(4);
            field.setMaxLines(8);
            field.setGravity(Gravity.TOP | Gravity.START);
            field.setTypeface(Typeface.MONOSPACE);
        } else {
            field.setSingleLine(true);
        }
        return field;
    }

    private static void copyText(Context context, String label, String text) {
        try {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, text));
        } catch (Throwable t) {
            toast(context, "Clipboard unavailable");
        }
    }

    private static String readClipboard(Context context) {
        try {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence text = clip.getItemAt(0).coerceToText(context);
            return text == null || text.length() == 0 ? null : text.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void shareText(Context context, String subject, String text) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, subject);
            send.putExtra(Intent.EXTRA_TEXT, text);
            Intent chooser = Intent.createChooser(send, subject);
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(chooser);
        } catch (Throwable t) {
            toast(context, "Nothing can share text here");
        }
    }

    private static void buildNav(Context context, LinearLayout column) {
        addSectionLabel(context, column, "Preview");
        NavPreview preview = new NavPreview(context);
        column.addView(preview.view);

        LinearLayout nav = addSection(context, column, "Icons");
        Runnable refresh = preview::refresh;
        addRow(context, nav, "Home", "nav_show_home", Config.getBlocked("nav_show_home", true), refresh);
        addRow(context, nav, "Search", "nav_show_search", Config.getBlocked("nav_show_search", true), refresh);
        addRow(context, nav, "Reels", "nav_show_reels", Config.getBlocked("nav_show_reels", false), refresh);
        addRow(context, nav, "Create", "nav_show_create", Config.getBlocked("nav_show_create", true), refresh);
        addRow(context, nav, "Messages", "nav_show_direct", Config.getBlocked("nav_show_direct", true), refresh);
        addRow(context, nav, "Profile", "nav_show_profile", Config.getBlocked("nav_show_profile", true), refresh);
        sealGroup(context, nav);

        // Instagram drops tabs between versions (451 has no Create tab). A toggle
        // for a tab the live bar does not have would do nothing, so it is greyed
        // out; outside the app the order is a guess and every row stays live.
        String[] tabs = {"feed_tab", "search_tab", "clips_tab", "creation_tab", "direct_tab", "profile_tab"};
        if (NavPreview.isLive(context)) {
            List<String> present = NavPreview.barOrder(context);
            for (int i = 0; i < tabs.length && i < nav.getChildCount(); i++) {
                if (present.contains(tabs[i])) continue;
                greyOut(nav.getChildAt(i));
                setSupport(nav.getChildAt(i), "Not available on this Instagram: its bar has no such icon.");
            }
        }
    }

    /** Disable a settings row and everything in it, dimmed like a disabled control. */
    private static void greyOut(View row) {
        if (row instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) row;
            for (int j = 0; j < group.getChildCount(); j++) group.getChildAt(j).setEnabled(false);
        }
        row.setEnabled(false);
        row.setClickable(false);
        row.setAlpha(0.38f);
    }

    private static void buildFeed(Context context, LinearLayout column) {
        LinearLayout feed = addGroup(context, column);
        for (String key : new String[]{"block_feed", "limit_following_feed", "block_suggested_feed", "block_ads_feed"}) {
            addRow(context, feed, Registry.label(key), key, effective(key));
        }
        sealGroup(context, feed);
    }

    /** The Direct inbox: the stories tray, next to the blocks that shape the inbox. */
    private static void buildMessages(Context context, LinearLayout column) {
        LinearLayout inbox = addGroup(context, column);
        addRow(context, inbox, "Stories in Messages", "show_stories_in_messages", Config.isStoriesInMessagesShown());
        for (String key : new String[]{"block_stories", "block_suggested_stories", "block_notes", "block_instants"}) {
            addRow(context, inbox, Registry.label(key), key, effective(key));
        }
        sealGroup(context, inbox);
    }

    private static void buildPrivacy(Context context, LinearLayout column) {
        LinearLayout privacy = addGroup(context, column);
        addRow(context, privacy, "Privacy mode", "privacy_mode", Config.isPrivacyModeEnabled());
        addRow(context, privacy, "Very strict privacy", "strict_privacy_mode", Config.isStrictPrivacyModeEnabled());
        addRow(context, privacy, Registry.label("block_ads"), "block_ads", effective("block_ads"));
        addRow(context, privacy, Registry.label("block_ads_feed"), "block_ads_feed", effective("block_ads_feed"));
        sealGroup(context, privacy);

        // Privacy choices, not distractions: the permanent lock leaves them alone.
        LinearLayout ghost = addSection(context, column, "Ghost mode");
        for (String key : GHOST_KEYS) addRow(context, ghost, Registry.label(key), key, Config.getConfigured(key));
        sealGroup(context, ghost);

        LinearLayout report = addSection(context, column, "Transparency");
        int hidden = 0, blocked = 0;
        for (Block.Reason reason : Block.Reason.values()) {
            if (reason.hidden) hidden += Block.blockedCount(reason);
            else blocked += Block.blockedCount(reason);
        }
        addSectionRow(context, report, "eye_off", "What is blocked",
                hidden + " response(s) hidden, " + blocked + " request(s) blocked since Instagram started",
                () -> showCard(context, "What is blocked",
                        blockedExplanation(), null, null, null, "Close", null));
        sealGroup(context, report);
    }

    /** Counts of this session, then every endpoint by level: the Privacy page's card. */
    private static String blockedExplanation() {
        StringBuilder text = new StringBuilder("Since Instagram started:\n");
        for (Block.Reason reason : Block.Reason.values()) {
            text.append("• ").append(reason.label).append(": ").append(Block.blockedCount(reason))
                    .append(reason.hidden ? " hidden\n" : " blocked\n");
        }
        text.append("\nHidden surfaces are still requested, as on stock Instagram: their content is "
                + "emptied once it arrives. Ads, promotions and the trackers of the privacy levels are "
                + "cancelled before they leave the phone, all of them by default.\n");
        int through = Block.letThroughCount();
        text.append("\nTracking-like requests let through: ").append(through).append('\n');
        for (String path : Block.letThroughPaths()) text.append("  ").append(path).append('\n');
        if (through > 0) {
            text.append(Config.isStrictPrivacyModeEnabled()
                    ? "These are not on any list yet: the report in Diagnostics helps add them.\n"
                    : "A higher privacy level blocks more of them.\n");
        }
        appendEndpoints(text, "Reels, hidden on arrival", Config.isReelsBlocked(), Block.REELS);
        appendEndpoints(text, "Ads, blocked", Config.isAdsBlocked(), Block.ADS);
        appendEndpoints(text, "Story ads, hidden on arrival", Config.isAdsBlocked(), Block.INJECTED_ADS);
        appendEndpoints(text, "Suggestions, hidden on arrival", Config.isSuggestedBlocked(), Block.SUGGESTED);
        appendEndpoints(text, "Instagram promotions, blocked", Config.isPromotionsBlocked(), Block.PROMOTIONS);
        appendEndpoints(text, "Level 2, privacy mode",
                Config.isPrivacyModeEnabled() || Config.isStrictPrivacyModeEnabled(), Block.PRIVACY_TRACKING_PATHS);
        appendEndpoints(text, "Level 3, very strict", Config.isStrictPrivacyModeEnabled(), Block.STRICT_PRIVACY_TRACKS);
        appendEndpoints(text, "Ghost mode, story views blocked", Config.isGhostStoryViews(),
                new String[] {"/api/v1/media/seen/?reel=<id>"});
        appendEndpoints(text, "Comments, lists blocked", Config.isCommentsBlocked(),
                new String[] {"/api/v1/media/<id>/comments/"});
        return text.toString().trim();
    }

    private static void appendEndpoints(StringBuilder text, String title, boolean on, String[] paths) {
        text.append('\n').append(title).append(on ? " (on)" : " (off)").append(":\n");
        for (String path : paths) text.append("  ").append(path).append('\n');
    }

    private static void buildLanding(Context context, LinearLayout column) {
        LinearLayout landing = addGroup(context, column);
        buildLandingOptions(context, landing, new Runnable[1]);
        sealGroup(context, landing);
    }

    private static void buildDisplay(Context context, LinearLayout column) {
        LinearLayout display = addGroup(context, column);
        addRow(context, display, "Force dark (disable HDR)", "force_sdr", Config.isForceSdr());
        addRow(context, display, Registry.label("grayscale"), "grayscale", Config.isGrayscale());
        addRow(context, display, "Instagram popups", "hide_toasts", Config.arePopupsHidden());
        sealGroup(context, display);
    }

    /**
     * The profile the current settings match, or "custom". Mirrors what
     * {@link Config#applyInterfaceProfile} writes: the two Messages-first
     * profiles differ by the Search icon, Familiar keeps Home.
     */
    static String detectInterfaceProfile() {
        String landing = Config.getLandingPage();
        boolean homeOn = Config.isHomeTabShown();
        boolean searchOn = Config.isNavTabShown("nav_show_search");
        boolean directOn = Config.isNavTabShown("nav_show_direct");
        if ("direct".equals(landing) && !homeOn && directOn) {
            return searchOn ? "minimal" : "compact";
        }
        if ("home".equals(landing) && homeOn && searchOn && !Config.isFeedBlocked()) {
            return "familiar";
        }
        return "custom";
    }

    private static void renderInterfacePreview(Context context, TextView preview, String profile) {
        String message = Config.interfaceProfileSummary(profile);
        if ("minimal".equals(profile)) {
            message = "Messages first, feed hidden, a single clean bar and minimal clutter.";
        } else if ("compact".equals(profile)) {
            message = "A slimmer layout: Home stays optional, Search and Messages stay available, Reels and ads stay muted.";
        } else if ("familiar".equals(profile)) {
            message = "The app stays recognisable: Home and Search remain visible, while the worst distractions are still hidden.";
        }
        preview.setText(message);
    }

    private static String deriveInterfaceProfile(int mainScreen, int density, int clutter) {
        if (mainScreen == 0) return "minimal";
        if (mainScreen == 2) return "compact";
        if (density == 2 || clutter == 2) return "compact";
        return "familiar";
    }

    private static void buildInterfaceSetup(Context context, LinearLayout column) {
        buildInterfaceSetup(context, column, null);
    }

    private static void buildInterfaceSetup(Context context, LinearLayout column, Pages pages) {
        if (pages != null) {
            pages.dialog.onBack = () -> pages.open("Presets",
                    "Apply a whole layout at once: a preset bar, or the assistant's suggestion.",
                    (ctx, col) -> buildPresets(ctx, col, pages));
        }
        addSectionLabel(context, column, "Interface assistant");

        TextView intro = new TextView(context);
        body(intro);
        intro.setText("Answer a compact questionnaire to suggest a cleaner layout. You can choose the quick path (5 questions) or the deeper path (20 questions). At the end, Feurstagram tells you exactly what it will enable or disable before it applies anything.");
        intro.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 12));
        column.addView(intro);

        Button quick = makeButton(context, "Quick path • 5 questions", PRIMARY, ON_PRIMARY, true);
        quick.setOnClickListener(v -> launchInterfaceQuiz(context, column, pages, 5, "Quick path"));
        column.addView(quick, stackedButtonParams(context, 12));

        Button longRun = makeButton(context, "Detailed path • up to 20 questions", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        longRun.setOnClickListener(v -> launchInterfaceQuiz(context, column, pages, 20, "Detailed path"));
        column.addView(longRun, stackedButtonParams(context, 12));

        Button usePreset = makeButton(context, "Back to presets", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        usePreset.setOnClickListener(v -> {
            if (pages != null) {
                pages.open("Presets", "Apply a whole layout at once: a preset bar, or the assistant's suggestion.",
                        (ctx, col) -> buildPresets(ctx, col, pages));
            }
        });
        column.addView(usePreset, stackedButtonParams(context, 12));
    }

    private static final class QuizQuestion {
        final String question;
        final String[] options;
        final int[][] weights;

        QuizQuestion(String question, String[] options, int[][] weights) {
            this.question = question;
            this.options = options;
            this.weights = weights;
        }
    }

    private static void launchInterfaceQuiz(Context context, LinearLayout column, Pages pages,
                                          int maxQuestions, String modeLabel) {
        final QuizQuestion[] questions = buildQuizQuestions(maxQuestions);
        final int[] current = {0};
        final int[] picks = new int[questions.length];
        for (int i = 0; i < picks.length; i++) picks[i] = -1;

        final Runnable[] render = new Runnable[1];
        render[0] = new Runnable() {
            @Override
            public void run() {
                column.removeAllViews();
                addSectionLabel(context, column, modeLabel + " • question " + (current[0] + 1) + "/" + questions.length);

                TextView question = new TextView(context);
                headline(question);
                question.setText(questions[current[0]].question);
                question.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 8));
                column.addView(question);

                // Built before the options so a pick can enable it: it opens
                // disabled until the question has an answer.
                Button next = makeButton(context, current[0] == questions.length - 1 ? "Review the proposal" : "Next question", PRIMARY, ON_PRIMARY, true);
                Runnable syncNext = () -> {
                    boolean answered = picks[current[0]] >= 0;
                    next.setEnabled(answered);
                    next.setAlpha(answered ? 1f : 0.38f);
                };
                syncNext.run();

                LinearLayout choices = addSection(context, column, "Options");
                final List<RadioButton> marks = new ArrayList<>();
                for (int i = 0; i < questions[current[0]].options.length; i++) {
                    final int index = i;
                    LinearLayout row = makeRow(context, choices, questions[current[0]].options[i], null);
                    RadioButton mark = new RadioButton(context);
                    mark.setClickable(false);
                    mark.setFocusable(false);
                    mark.setChecked(picks[current[0]] == index);
                    mark.setButtonTintList(buildStateList(PRIMARY, OUTLINE));
                    row.addView(mark);
                    marks.add(mark);
                    row.setOnClickListener(v -> {
                        picks[current[0]] = index;
                        for (int j = 0; j < marks.size(); j++) {
                            marks.get(j).setChecked(j == index);
                        }
                        syncNext.run();
                    });
                }
                sealGroup(context, choices);

                next.setOnClickListener(v -> {
                    if (picks[current[0]] < 0) return;
                    if (current[0] == questions.length - 1) {
                        String profile = deriveQuizProfile(questions, picks);
                        List<String> changes = profileChanges(profile);
                        renderReview(context, column, pages, profile, changes, modeLabel);
                        return;
                    }
                    current[0]++;
                    render[0].run();
                });
                column.addView(next, stackedButtonParams(context, 12));

                // One question back, or out to the setup page from the first.
                Runnable goBack = () -> {
                    if (current[0] > 0) {
                        current[0]--;
                        render[0].run();
                    } else {
                        column.removeAllViews();
                        buildInterfaceSetup(context, column, pages);
                    }
                };
                if (pages != null) pages.dialog.onBack = goBack;
                Button back = makeButton(context, current[0] > 0 ? "Previous question" : "Back",
                        SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
                back.setOnClickListener(v -> goBack.run());
                column.addView(back, stackedButtonParams(context, 12));
            }
        };
        render[0].run();
    }

    private static void renderReview(Context context, LinearLayout column, Pages pages, String profile,
                                   List<String> changes, String modeLabel) {
        column.removeAllViews();
        Runnable refuse = () -> {
            column.removeAllViews();
            buildInterfaceSetup(context, column, pages);
        };
        if (pages != null) pages.dialog.onBack = refuse;
        addSectionLabel(context, column, "Review and apply");

        TextView profileCard = new TextView(context);
        body(profileCard);
        profileCard.setText("Recommended profile: " + Config.interfaceProfileTitle(profile) + "\n" + Config.interfaceProfileSummary(profile));
        profileCard.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8));
        column.addView(profileCard);

        LinearLayout summary = addSection(context, column, "What this will change");
        for (String change : changes) {
            makeRow(context, summary, change, null);
        }
        sealGroup(context, summary);

        Button accept = makeButton(context, "Accept and apply", PRIMARY, ON_PRIMARY, true);
        accept.setOnClickListener(v -> {
            Config.applyInterfaceProfile(profile);
            Config.setNeedsRestart();
            Toast.makeText(context, modeLabel + " applied. Tap Done to restart Instagram.", Toast.LENGTH_LONG).show();
            if (pages != null) {
                pages.showOverview(true);
            }
        });
        column.addView(accept, stackedButtonParams(context, 12));

        Button reject = makeButton(context, "Refuse and keep my settings", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        reject.setOnClickListener(v -> refuse.run());
        column.addView(reject, stackedButtonParams(context, 12));
    }

    private static QuizQuestion[] buildQuizQuestions(int maxQuestions) {
        List<QuizQuestion> all = new ArrayList<>();
        all.add(new QuizQuestion(
                "What should Instagram open on first?",
                new String[]{"Messages first", "Home feed first", "Search first"},
                new int[][]{{3, 1, 0}, {0, 2, 1}, {1, 1, 3}}));
        all.add(new QuizQuestion(
                "How compact do you want the tab bar?",
                new String[]{"Very compact", "Balanced", "Classic"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "How strict should the clutter filter be?",
                new String[]{"Hide most extras", "Keep a balance", "Keep the usual feel"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Which landing page do you prefer?",
                new String[]{"Messages", "Home", "Search"},
                new int[][]{{3, 2, 0}, {0, 1, 3}, {1, 2, 1}}));
        all.add(new QuizQuestion(
                "How much of the feed should stay visible?",
                new String[]{"Very little", "A light version", "Keep it normal"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Do you want Stories to stay visible in the inbox?",
                new String[]{"Yes, keep them visible", "Only in some cases", "No, hide them"},
                new int[][]{{2, 1, 0}, {1, 2, 1}, {0, 1, 2}}));
        all.add(new QuizQuestion(
                "Should suggestions and promoted content disappear?",
                new String[]{"Yes, remove them", "A little", "No, leave them"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "How important is quick access to direct messages?",
                new String[]{"Very important", "Important", "Less important"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Do you want a cleaner home page or a more familiar one?",
                new String[]{"Cleaner and more empty", "Balanced", "Familiar and busy"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "What matters more: speed or familiarity?",
                new String[]{"Speed and fewer distractions", "Balance", "Familiarity"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Should Explore and Reels be minimised?",
                new String[]{"Yes, hide them", "Sometimes", "No, keep them"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Notes and instants: do you want them gone?",
                new String[]{"Hide them", "Leave some", "Keep them visible"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Should the app feel more private and quiet?",
                new String[]{"Yes, very quiet", "More or less", "No, leave it normal"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "What about the profile and creation actions?",
                new String[]{"Hide or reduce them", "Only a bit", "Keep them visible"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Do you want fewer suggestions in the feed?",
                new String[]{"Exactly, hide them", "Some, but not all", "No, keep them"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "How should Search behave?",
                new String[]{"Keep it compact and quiet", "Balanced", "Classic and visible"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "What about notifications and prompts?",
                new String[]{"Reduce them heavily", "Moderately", "Keep them standard"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Should ads be suppressed?",
                new String[]{"Yes, hide ads", "Only reduce them", "Keep ads"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "How important is a familiar Instagram feel?",
                new String[]{"Not important", "Somewhat", "Very important"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));
        all.add(new QuizQuestion(
                "Final direction",
                new String[]{"I want the cleanest setup", "I want a balanced setup", "I want the most familiar setup"},
                new int[][]{{3, 2, 0}, {1, 3, 1}, {0, 1, 3}}));

        QuizQuestion[] array = all.toArray(new QuizQuestion[0]);
        if (maxQuestions >= array.length) return array;
        QuizQuestion[] selected = new QuizQuestion[maxQuestions];
        System.arraycopy(array, 0, selected, 0, maxQuestions);
        return selected;
    }

    private static String deriveQuizProfile(QuizQuestion[] questions, int[] picks) {
        int[] scores = new int[]{0, 0, 0};
        for (int i = 0; i < questions.length; i++) {
            if (picks[i] < 0) continue;
            int[] weights = questions[i].weights[picks[i]];
            scores[0] += weights[0];
            scores[1] += weights[1];
            scores[2] += weights[2];
        }
        if (scores[0] >= scores[1] && scores[0] >= scores[2]) return "minimal";
        if (scores[1] >= scores[0] && scores[1] >= scores[2]) return "compact";
        return "familiar";
    }

    private static List<String> profileChanges(String profile) {
        List<String> changes = new ArrayList<>();
        if ("minimal".equals(profile)) {
            changes.add("Hide the home feed, Explore and Reels");
            changes.add("Hide Instants, Notes, suggestions and ads");
            changes.add("Keep Stories");
            changes.add("Bar: Search, Messages, Profile (Home hidden)");
            changes.add("Open on Messages");
            return changes;
        }
        if ("compact".equals(profile)) {
            changes.add("Hide the home feed and Reels, keep Explore");
            changes.add("Hide Instants, Notes, suggestions and ads");
            changes.add("Keep Stories");
            changes.add("Bar: Messages, Profile (Home and Search hidden)");
            changes.add("Open on Messages");
            return changes;
        }
        changes.add("Keep the home feed, Explore and Reels content");
        changes.add("Hide Instants, Notes, suggestions and ads");
        changes.add("Keep Stories");
        changes.add("Bar: Home, Search, Messages, Profile (Reels icon hidden)");
        changes.add("Open on Home");
        return changes;
    }

    /**
     * "Update available" (or the download under way): opens the update page,
     * through the same path as "Check for updates", so it always offers what the
     * server has now for the channel in force, and brings back an update already
     * running instead of starting a second one.
     */
    private static void addUpdateRow(Context context, LinearLayout group) {
        if (UpdateChecker.isUpdating()) {
            addSectionRow(context, group, "download", "Update in progress",
                    "Tap to see the download", () -> UpdateChecker.checkNow(context));
        } else {
            addSectionRow(context, group, "download", "Update available",
                    "FeurStagram " + UpdateChecker.pendingUpdateName() + ", you have "
                            + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME,
                    () -> UpdateChecker.checkNow(context));
        }
    }

    private static void buildUpdates(Context context, LinearLayout column) {
        if (UpdateChecker.isUpdating() || UpdateChecker.hasPendingUpdate()) {
            LinearLayout pending = addGroup(context, column);
            addUpdateRow(context, pending);
            sealGroup(context, pending);
        }
        LinearLayout build = addGroup(context, column);
        String instagram = Health.instagramVersion(context);
        makeRow(context, build, "Feurstagram " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME
                        + " (" + UpdateChecker.CURRENT_CUSTOM_VERSION_CODE + ")",
                "Source commit " + BuildConfig.GIT_COMMIT + ", " + BuildConfig.COMMIT_DATE
                        + "\nInstagram " + (instagram == null ? "unknown" : instagram) + ": "
                        + Health.status(instagram).label.toLowerCase(java.util.Locale.ROOT));
        sealGroup(context, build);

        LinearLayout updates = addGroup(context, column);
        addRow(context, updates, "Automatic update check", "auto_update", Config.isAutoUpdateEnabled());
        addRow(context, updates, "Early-access beta builds", "beta_updates", Config.isBetaUpdatesEnabled());
        sealGroup(context, updates);

        // What the running version changed, readable at any time: the "What's new"
        // page only shows itself once, right after the update.
        Button whatsNew = makeButton(context, "What's new in " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME,
                SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        whatsNew.setOnClickListener(v -> UpdateChecker.showCurrentNotes(context));
        column.addView(whatsNew, stackedButtonParams(context, 12));

        Button checkUpdate = makeButton(context, "Check for updates", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        checkUpdate.setOnClickListener(v -> UpdateChecker.checkNow(context));
        column.addView(checkUpdate, stackedButtonParams(context, 12));

        Button history = makeButton(context, "Version history", SURFACE_CONTAINER_HIGH, ON_SURFACE, true);
        history.setOnClickListener(v -> UpdateChecker.showVersionHistory(context));
        column.addView(history, stackedButtonParams(context, 12));
    }

    private static String displaySummary() {
        String dark = Config.isForceSdr() ? "Force dark on" : "Force dark off";
        String popups = Config.arePopupsHidden() ? "popups hidden" : "popups shown";
        return dark + ", " + popups + (Config.isGrayscale() ? ", grayscale" : "");
    }

    private static String landingLabel(String value) {
        // "home" with the Home icon hidden: the landing redirect opens the first icon.
        if (!Config.isLandingAvailable(value)) return "First icon on the bar";
        for (int i = 0; i < LANDING_VALUES.length; i++) {
            if (LANDING_VALUES[i].equals(value)) return LANDING_LABELS[i];
        }
        return LANDING_LABELS[0];
    }

    private static String defaultModeLabel(String value) {
        if ("custom".equals(value)) return "Custom composition";
        if ("mode1".equals(value)) return "Mode 1 • Messages / Search / Profile";
        if ("mode2".equals(value)) return "Mode 2 • Messages / Profile";
        return "Mode 3 • Home / Messages / Search / Profile";
    }

    /** The shown icons, in bar order, e.g. "Home, Messages, Search, Profile". */
    private static String navSummary(Context context) {
        StringBuilder out = new StringBuilder();
        for (String tab : NavPreview.barOrder(context)) {
            if (!NavPreview.isShown(tab)) continue;
            if (out.length() > 0) out.append(", ");
            out.append(NavPreview.label(tab));
        }
        return out.toString();
    }

    /**
     * A row that opens a section page: Instagram's own outline icon, the name, a
     * one-line summary of the current state, and a chevron.
     */
    private static void addSectionRow(Context context, LinearLayout parent, String icon, String label,
                                      String summary, Runnable onClick) {
        LinearLayout row = makeRow(context, parent, label, summary);
        Drawable glyph = igIcon(context, ON_SURFACE, "instagram_" + icon + "_pano_outline_24",
                "instagram_" + icon + "_outline_24", "instagram_settings_pano_outline_24",
                "instagram_settings_outline_24");
        if (glyph != null) {
            ImageView lead = new ImageView(context);
            lead.setImageDrawable(glyph);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24));
            lp.setMargins(0, 0, dp(context, 16), 0);
            row.addView(lead, 0, lp);
        }
        Drawable chevron = igIcon(context, ON_SURFACE_VARIANT, "instagram_chevron_right_pano_outline_24",
                "instagram_chevron_right_outline_24");
        if (chevron != null) {
            ImageView trail = new ImageView(context);
            trail.setImageDrawable(chevron);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
            lp.setMargins(dp(context, 12), 0, 0, 0);
            row.addView(trail, lp);
        }
        row.setOnClickListener(v -> onClick.run());
    }

    /**
     * A live picture of the bottom bar: the icons that will show, in the order
     * Instagram lays them out, redrawn as the toggles below change.
     */
    private static final class NavPreview {
        private static final String[] DEFAULT_ORDER = {
                "feed_tab", "clips_tab", "direct_tab", "search_tab", "creation_tab", "profile_tab",
        };

        final LinearLayout view;
        private final Context context;
        private final List<String> order;

        NavPreview(Context context) {
            this.context = context;
            this.order = barOrder(context);
            view = new LinearLayout(context);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setMinimumHeight(dp(context, 64));
            view.setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8));
            view.setBackground(roundedRect(SURFACE_CONTAINER, CORNER_L, context));
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            refresh();
        }

        void refresh() {
            view.removeAllViews();
            for (String tab : order) {
                if (!isShown(tab)) continue;
                Drawable glyph = glyph(context, tab);
                if (glyph == null) continue;
                ImageView icon = new ImageView(context);
                icon.setImageDrawable(glyph);
                icon.setScaleType(ImageView.ScaleType.CENTER);
                view.addView(icon, new LinearLayout.LayoutParams(0, dp(context, 48), 1f));
            }
        }

        /** Whether the live tab bar can be read, so {@link #barOrder} is Instagram's own. */
        static boolean isLive(Context context) {
            if (!(context instanceof Activity)) return false;
            return Hiders.tabBar(((Activity) context).getWindow().getDecorView()) != null;
        }

        /** The tab ids in the live bar's order, or a fixed order outside the app. */
        static List<String> barOrder(Context context) {
            List<String> out = new ArrayList<>();
            if (context instanceof Activity) {
                ViewGroup group = Hiders.tabBar(((Activity) context).getWindow().getDecorView());
                if (group != null) {
                    for (int i = 0; i < group.getChildCount(); i++) {
                        int id = group.getChildAt(i).getId();
                        if (id == View.NO_ID) continue;
                        try {
                            out.add(context.getResources().getResourceEntryName(id));
                        } catch (Throwable ignored) {
                            // unnamed child: not a tab
                        }
                    }
                }
            }
            if (out.isEmpty()) {
                for (String tab : DEFAULT_ORDER) out.add(tab);
            }
            return out;
        }

        static boolean isShown(String tab) {
            String key = Config.navKeyForTab(tab);
            return key != null && Config.isNavTabShown(key);
        }

        static String label(String tab) {
            switch (tab) {
                case "feed_tab": return "Home";
                case "clips_tab": return "Reels";
                case "direct_tab": return "Messages";
                case "search_tab": return "Search";
                case "creation_tab": return "Create";
                case "profile_tab": return "Profile";
                default: return tab;
            }
        }

        private static Drawable glyph(Context context, String tab) {
            switch (tab) {
                case "feed_tab": return igIcon(context, ON_SURFACE, "instagram_home_pano_filled_24",
                        "instagram_home_pano_outline_24");
                case "clips_tab": return igIcon(context, ON_SURFACE, "instagram_reels_pano_outline_24");
                case "direct_tab": return igIcon(context, ON_SURFACE, "instagram_direct_pano_outline_24",
                        "instagram_direct_outline_24");
                case "search_tab": return igIcon(context, ON_SURFACE, "instagram_search_pano_outline_24");
                case "creation_tab": return igIcon(context, ON_SURFACE, "instagram_add_pano_outline_24",
                        "instagram_add_outline_24");
                case "profile_tab": return igIcon(context, ON_SURFACE, "instagram_user_pano_outline_24");
                default: return null;
            }
        }
    }

    /**
     * One of Instagram's own icons, by resource name, tinted for our surface: the
     * first of {@code names} that exists, or null. Nothing is bundled: the icon
     * set is the host app's, so it looks like the rest of Instagram, and a name
     * that disappears in a later build only drops the icon.
     */
    static Drawable igIcon(Context context, int tint, String... names) {
        android.content.res.Resources res = context.getResources();
        for (String name : names) {
            int id = res.getIdentifier(name, "drawable", context.getPackageName());
            if (id == 0) id = res.getIdentifier(name, "drawable", "com.instagram.android");
            if (id == 0) continue;
            try {
                Drawable drawable = context.getDrawable(id);
                if (drawable == null) continue;
                drawable = drawable.mutate();
                drawable.setTint(tint);
                return drawable;
            } catch (Throwable ignored) {
                // not loadable in this build; try the next name
            }
        }
        return null;
    }

    private static GradientDrawable oval(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    /** An unlabelled group, for a section page whose title already names it. */
    private static LinearLayout addGroup(Context context, LinearLayout parent) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(context, 16), 0, 0);
        parent.addView(group, lp);
        return group;
    }

    private static LinearLayout.LayoutParams stackedButtonParams(Context context, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(context, topDp), 0, 0);
        return lp;
    }

    private static void onDone(Context context) {
        if (context == null) return;
        // Drafts are written here and only here; the write marks the restart.
        Config.applyPendingChanges();
        // A change restarts straight away (no dialog to back out of).
        if (Config.isRestartPending()) {
            CacheCleaner.clearAndRestart(context);
            return;
        }
        showConfirm(context, "Restart Instagram?",
                "Feurstagram will clear the cache and restart the app to apply your changes.",
                "Restart", PRIMARY, ON_PRIMARY,
                () -> CacheCleaner.clearAndRestart(context));
    }

    /** What the lock freezes, by label. */
    private static List<String> frozenLabels() {
        List<String> out = new ArrayList<>();
        for (Registry.Toggle toggle : Registry.TOGGLES) {
            if (Config.isLockable(toggle.key) && Config.hidesSurface(toggle.key, Config.getConfigured(toggle.key))) {
                out.add(toggle.label);
            }
        }
        return out;
    }

    private static String frozenSummary() {
        int count = frozenLabels().size();
        return count + (count == 1 ? " setting frozen" : " settings frozen") + ", tap for details";
    }

    private static String hardcoreExplanation() {
        StringBuilder text = new StringBuilder("These stay hidden on this installation:\n");
        for (String label : frozenLabels()) text.append("• ").append(label).append('\n');
        text.append("\nYou can still hide more; anything hidden is frozen from the next time these "
                + "settings open. Only reinstalling Feurstagram (which also signs you out) undoes it.");
        return text.toString();
    }

    private static void confirmHardcore(Context context) {
        if (context == null) return;
        // The lock button wrote the page's drafts: they need a restart either way.
        Runnable restartIfNeeded = () -> {
            if (Config.isRestartPending()) CacheCleaner.clearAndRestart(context);
        };
        if (Config.isHardcoreMode()) {
            Toast.makeText(context, "Permanent lock is already enabled", Toast.LENGTH_LONG).show();
            restartIfNeeded.run();
            return;
        }
        List<String> frozen = frozenLabels();
        StringBuilder text = new StringBuilder();
        if (frozen.isEmpty()) {
            text.append("Nothing is hidden right now, so nothing is frozen yet.\n");
        } else {
            text.append("This freezes, for good on this installation:\n");
            for (String label : frozen) text.append("• ").append(label).append('\n');
        }
        text.append("\nYou will still be able to hide more, and what you hide is frozen too. "
                + "Showing any of it again needs a reinstall, which also signs you out of Instagram.");
        showCard(context, "Enable permanent lock?", text.toString(), null, "Enable lock", () -> {
            Config.enableHardcoreMode();
            Health.record("Permanent lock enabled");
            Toast.makeText(context, "Permanent lock enabled.", Toast.LENGTH_LONG).show();
            restartIfNeeded.run();
        }, "Cancel", restartIfNeeded);
    }

    // --- Confirmation cards ---------------------------------------------------

    /**
     * A centred card: title, optional body text, optional extra view (a text
     * field, a list), and up to two actions. {@code onCancel} runs for the
     * second action and for Back or a tap outside; {@code confirmText} null
     * leaves a single closing action.
     *
     * @return the dialog, already shown, or null if it could not be
     */
    static Dialog showCard(Context context, String titleText, String bodyText, View extra,
                           String confirmText, Runnable onConfirm, String cancelText, Runnable onCancel) {
        try {
            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            FrameLayout frame = cardFrame(context);
            LinearLayout card = addCard(context, frame);

            TextView title = new TextView(context);
            title.setText(titleText);
            titleLarge(title);
            card.addView(title);

            ScrollView bodyScroll = new ScrollView(context);
            bodyScroll.setVerticalScrollBarEnabled(false);
            LinearLayout inner = new LinearLayout(context);
            inner.setOrientation(LinearLayout.VERTICAL);
            if (bodyText != null) {
                TextView body = new TextView(context);
                body.setText(bodyText);
                body(body);
                body.setPadding(0, dp(context, 10), 0, 0);
                inner.addView(body);
            }
            if (extra != null) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, dp(context, 16), 0, 0);
                inner.addView(extra, lp);
            }
            bodyScroll.addView(inner);
            card.addView(bodyScroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            boundToFrame(frame, card, bodyScroll);

            LinearLayout buttons = new LinearLayout(context);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            buttonsLp.setMargins(0, dp(context, 24), 0, 0);
            card.addView(buttons, buttonsLp);

            if (onCancel != null) dialog.setOnCancelListener(d -> onCancel.run());
            Button cancel = makeButton(context, cancelText == null ? "Cancel" : cancelText, 0, ON_SURFACE, false);
            cancel.setBackground(outlined(context, OUTLINE_VARIANT));
            cancel.setOnClickListener(v -> dialog.cancel());
            buttons.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (confirmText != null) {
                View spacer = new View(context);
                buttons.addView(spacer, new LinearLayout.LayoutParams(dp(context, 8), 1));
                Button confirm = makeButton(context, confirmText, PRIMARY, ON_PRIMARY, true);
                confirm.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (onConfirm != null) onConfirm.run();
                });
                buttons.addView(confirm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }

            dialog.setContentView(frame);
            dialog.setCanceledOnTouchOutside(true);
            styleWindow(dialog, 0, 0.6f);
            if (extra instanceof android.widget.EditText && dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                extra.requestFocus();
            }
            dialog.show();
            return dialog;
        } catch (Throwable t) {
            Toast.makeText(context, "Unable to open this card", Toast.LENGTH_LONG).show();
            return null;
        }
    }

    /**
     * A centred card with a title, a body and two actions. Shared by the restart
     * and permanent-lock prompts, and shaped like {@link UpdateChecker}'s cards.
     */
    public static void showConfirm(Context context, String titleText, String bodyText,
                                   String confirmText, int confirmBg, int confirmFg,
                                   Runnable onConfirm) {
        try {
            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            FrameLayout frame = cardFrame(context);
            LinearLayout card = addCard(context, frame);

            TextView title = new TextView(context);
            title.setText(titleText);
            titleLarge(title);
            card.addView(title);

            // Scrollable, and the one thing allowed to shrink: a long warning must
            // not push the buttons off a short screen or a landscape phone.
            ScrollView bodyScroll = new ScrollView(context);
            bodyScroll.setVerticalScrollBarEnabled(false);
            TextView body = new TextView(context);
            body.setText(bodyText);
            body(body);
            body.setPadding(0, dp(context, 10), 0, 0);
            bodyScroll.addView(body);
            card.addView(bodyScroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            boundToFrame(frame, card, bodyScroll);

            LinearLayout buttons = new LinearLayout(context);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            buttonsLp.setMargins(0, dp(context, 24), 0, 0);
            card.addView(buttons, buttonsLp);

            Button cancel = makeButton(context, "Cancel", 0, ON_SURFACE, false);
            cancel.setBackground(outlined(context, OUTLINE_VARIANT));
            cancel.setOnClickListener(v -> dialog.dismiss());
            buttons.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View spacer = new View(context);
            buttons.addView(spacer, new LinearLayout.LayoutParams(dp(context, 8), 1));

            Button confirm = makeButton(context, confirmText, confirmBg, confirmFg, true);
            confirm.setOnClickListener(v -> {
                dialog.dismiss();
                onConfirm.run();
            });
            buttons.addView(confirm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            dialog.setContentView(frame);
            dialog.setCanceledOnTouchOutside(true);
            styleWindow(dialog, 0, 0.6f);
            dialog.show();
        } catch (Throwable t) {
            Toast.makeText(context, "Unable to open confirmation", Toast.LENGTH_LONG).show();
        }
    }

    /**
     * The full-window frame a centred card sits in: padded for the system bars and
     * the cutout, so a card never slips under them however the device is held.
     */
    public static FrameLayout cardFrame(Context context) {
        final FrameLayout frame = new FrameLayout(context);
        applyPageInsets(frame, 20, 20, CARD_MAX_WIDTH_DP);
        return frame;
    }

    /** M3 keeps dialogs narrow; past this they stop reading as a dialog. */
    private static final int CARD_MAX_WIDTH_DP = 520;

    /** Add the card itself, centred, to a {@link #cardFrame}. */
    public static LinearLayout addCard(Context context, FrameLayout frame) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedRect(SURFACE_CONTAINER, CORNER_XL, context));
        int pad = dp(context, 24);
        card.setPadding(pad, pad, pad, pad);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        frame.addView(card, lp);
        return card;
    }

    /**
     * Keep {@code card} inside {@code frame} by shrinking {@code growable} — the one
     * child allowed to give up height — when the card would otherwise be taller than
     * the space actually available. This is what lets a long release-notes block
     * survive landscape, a short screen or a three-button navigation bar instead of
     * pushing the buttons off the bottom.
     */
    public static void boundToFrame(final FrameLayout frame, final View card, final View growable) {
        // A global-layout listener, not frame.addOnLayoutChangeListener: the frame
        // fills the window and so never changes bounds, while the things that
        // matter — insets arriving a frame late, the card growing once the notes
        // are measured, a rotation — all show up as ordinary layout passes.
        frame.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            int available = frame.getHeight() - frame.getPaddingTop() - frame.getPaddingBottom();
            if (available <= 0 || card.getWidth() == 0) return;
            ViewGroup.LayoutParams lp = growable.getLayoutParams();
            // The card's laid-out height can't tell: it is capped at the space
            // available, its last children (the buttons) squeezed to fit. Its
            // natural height is what it would take with no limit.
            card.measure(View.MeasureSpec.makeMeasureSpec(card.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int overflow = card.getMeasuredHeight() - available;
            if (overflow > 0) {
                int height = Math.max(dp(frame.getContext(), 72), growable.getMeasuredHeight() - overflow);
                if (lp.height != height) {
                    lp.height = height;
                    growable.setLayoutParams(lp);
                }
            } else if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT
                    && overflow < -dp(frame.getContext(), 8)) {
                // Room came back (rotation, bars hidden): let it grow and re-measure.
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                growable.setLayoutParams(lp);
            }
        });
    }

    private static void openUrl(Context context, String url) {
        if (context == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(context, "No browser available", Toast.LENGTH_LONG).show();
        }
    }

    // --- Grouped lists --------------------------------------------------------

    /** A sentence-case section label, M3 Expressive style (not all-caps). */
    private static void addSectionLabel(Context context, LinearLayout parent, String text) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        label.setTextColor(ON_SURFACE_VARIANT);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setLetterSpacing(0.01f);
        label.setPadding(dp(context, 16), dp(context, 24), dp(context, 16), dp(context, 8));
        markHeading(label);
        parent.addView(label);
    }

    /** Section label plus the container its rows go into. */
    private static LinearLayout addSection(Context context, LinearLayout parent, String text) {
        addSectionLabel(context, parent, text);
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        parent.addView(group);
        return group;
    }

    /**
     * Give a finished group its connected shape: round on the outside, nearly
     * square where rows meet, with a hairline gap between them.
     */
    private static void sealGroup(Context context, LinearLayout group) {
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View row = group.getChildAt(i);
            float top = i == 0 ? CORNER_L : CORNER_JOINT;
            float bottom = i == count - 1 ? CORNER_L : CORNER_JOINT;
            row.setBackground(ripple(RIPPLE,
                    roundedRect(SURFACE_CONTAINER, context, top, top, bottom, bottom)));
            if (i < count - 1) {
                ViewGroup.LayoutParams lp = row.getLayoutParams();
                if (lp instanceof LinearLayout.LayoutParams) {
                    ((LinearLayout.LayoutParams) lp).bottomMargin = dp(context, ROW_GAP_DP);
                    row.setLayoutParams(lp);
                }
            }
        }
    }

    /** The shared skeleton of a list row: label, supporting text, trailing control. */
    private static LinearLayout makeRow(Context context, LinearLayout parent, String label, String support) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 20), dp(context, 16), dp(context, 20), dp(context, 16));
        row.setMinimumHeight(dp(context, 64));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView labelView = new TextView(context);
        labelView.setText(label);
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        labelView.setTextColor(ON_SURFACE);
        texts.addView(labelView);

        if (support != null) {
            TextView supportView = new TextView(context);
            supportView.setText(support);
            supportView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            supportView.setTextColor(ON_SURFACE_VARIANT);
            supportView.setLineSpacing(0f, 1.1f);
            supportView.setPadding(0, dp(context, 2), 0, 0);
            texts.addView(supportView);
        }

        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private static void addRow(Context context, LinearLayout parent, String label, String key, boolean value) {
        addRow(context, parent, label, key, value, null);
    }

    /**
     * @param onChanged run after the preference is written, for rows another
     *                  section depends on (the nav icons drive the landing picker)
     */
    private static void addRow(Context context, LinearLayout parent, String label, String key,
                               boolean value, Runnable onChanged) {
        // Locked rows say why, instead of silently refusing the tap.
        final String lockReason = Config.lockReason(key);
        LinearLayout row = makeRow(context, parent, label, rowNote(key));
        sRowNotes.add(() -> {
            if (row.isEnabled()) setSupport(row, rowNote(key));
        });

        ExpressiveSwitch toggle = new ExpressiveSwitch(context);
        toggle.setChecked(value);
        toggle.setContentDescription(label);
        describeAsControl(row, toggle, android.widget.Switch.class);
        final boolean opened = value;
        toggle.setOnCheckedChangeListener((btn, isChecked) -> {
            // Hardcore: a frozen surface cannot be revealed; snap it back to hidden.
            if (Config.isHardcoreMode() && Config.isLockable(key)
                    && !Config.hidesSurface(key, isChecked) && Config.wasHiddenAtBaseline(key)) {
                btn.setChecked(!isChecked);
                return;
            }
            // A draft only: Done writes it (and restarts), Back drops it. Back to
            // the value the page opened with is no change at all.
            if (isChecked == opened) {
                Config.clearPendingChange(key);
            } else {
                Config.setPendingBlocked(key, isChecked);
            }
            if (onChanged != null) onChanged.run();
            for (Runnable note : new ArrayList<>(sRowNotes)) note.run();
        });
        row.addView(toggle);
        row.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.toggle();
        });

        // Frozen by the permanent lock, or hidden by a running focus: the switch
        // is off limits, the row stays readable and says why when tapped.
        if (lockReason != null) {
            toggle.setEnabled(false);
            row.setAlpha(0.6f);
            row.setOnClickListener(v -> toast(context, lockReason));
        }
    }

    /**
     * What a row says under its label, by what weighs most: a restriction (the
     * permanent lock, a running focus), then compatibility (this Instagram lacks
     * what it needs), then a conflict (another setting voids it), then what it
     * does. Each kind is worded apart so they are never confused.
     */
    private static String rowNote(String key) {
        String lock = Config.lockReason(key);
        if (lock != null) return lock;
        Context app = Config.getAppContext();
        if (app != null) {
            for (Ids.Entry entry : Health.missingResources(app)) {
                if (key.equals(entry.key)) {
                    return "Not available on this Instagram: it lacks what this needs (" + entry.feature
                            + "). See Diagnostics.";
                }
            }
        }
        String conflict = conflictNote(key);
        if (conflict != null) return conflict;
        String text = supportText(key);
        return Registry.isExperimental(key) ? "Experimental. " + text : text;
    }

    /** Why a setting has no effect right now because of another one, or null. */
    private static String conflictNote(String key) {
        if (("limit_following_feed".equals(key) || "block_suggested_feed".equals(key)
                || "block_ads_feed".equals(key)) && effective("block_feed")) {
            return "No effect right now: the home feed is hidden.";
        }
        if (("block_suggested_stories".equals(key) || "show_stories_in_messages".equals(key))
                && effective("block_stories")) {
            return "No effect right now: Stories are hidden.";
        }
        if ("privacy_mode".equals(key) && Config.getConfigured("strict_privacy_mode")) {
            return "No effect right now: very strict privacy already includes it.";
        }
        return null;
    }

    /** Replace the supporting text of a row made by {@link #makeRow}. */
    private static void setSupport(View row, String text) {
        if (!(row instanceof ViewGroup) || ((ViewGroup) row).getChildCount() == 0) return;
        View texts = ((ViewGroup) row).getChildAt(0);
        if (texts instanceof ViewGroup && ((ViewGroup) texts).getChildCount() > 1
                && ((ViewGroup) texts).getChildAt(1) instanceof TextView) {
            ((TextView) ((ViewGroup) texts).getChildAt(1)).setText(text);
        }
    }

    /**
     * Make a row read as the control it holds: TalkBack announces one "switch"
     * (or "radio button") with its state and the row's texts, and keyboard focus
     * stops once on the row instead of twice.
     */
    private static void describeAsControl(View row, android.widget.CompoundButton control, Class<?> role) {
        control.setFocusable(false);
        control.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setFocusable(true);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host,
                                                          android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(role.getName());
                info.setCheckable(true);
                info.setChecked(control.isChecked());
                info.setEnabled(control.isEnabled());
            }
        });
    }

    /** Announce a title or section label as a heading, so TalkBack can jump between them. */
    private static void markHeading(TextView view) {
        if (android.os.Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    private static String supportText(String key) {
        if (key.equals("auto_update")) return "Check GitHub for a new version on launch.";
        if (key.equals("beta_updates")) return "Allow beta and preview builds to appear in the updater.";
        if (key.equals("privacy_mode")) {
            return "Block Instagram's logging, analytics, tracking and shopping requests. A client that "
                    + "sends none of them stands out: use at your own risk for your account.";
        }
        if (key.equals("strict_privacy_mode")) {
            return "Also block performance data, uploads to Meta and \"seen\" receipts. The most visible "
                    + "to Instagram: use at your own risk for your account.";
        }
        if (key.equals("block_ads")) {
            return "Ads delivered to stories, Reels, profiles, Explore and Direct: their requests are cancelled. "
                    + "Sponsored Reels and story ads go with them even when Reels and Stories are shown.";
        }
        if (key.equals("block_promotions")) {
            return "Instagram's own prompts: boost a post, try a feature, turn on notifications. "
                    + "Cancels the request instead of hiding the answer.";
        }
        if (key.equals("block_ads_feed")) return "Sponsored posts and ad units inside the home feed.";
        if (key.equals("block_suggested")) return "\"Suggested for you\" accounts on profiles, search and Direct.";
        if (key.equals("block_suggested_feed")) return "Suggested posts, Reels and accounts mixed into the home feed.";
        if (key.equals("block_suggested_stories")) return "Accounts you don't follow mixed into the story tray.";
        if (key.equals("limit_following_feed")) return "Show only accounts you follow (needs the home feed unblocked).";
        if (key.equals("block_feed")) return "Hide the home feed entirely, with everything mixed into it.";
        if (key.equals("hide_toasts")) return "Hide every Instagram popup, including “couldn’t refresh feed”.";
        if (key.equals("force_sdr")) return "Keep blacks deep by stopping Instagram forcing HDR on the UI.";
        if (key.equals("grayscale")) {
            return "Show Instagram without colour: interface, photos, Stories and Reels videos. Only on "
                    + "screen: what you save or share keeps its colours.";
        }
        if (key.equals("block_comments")) {
            return "Hide comment buttons, counts and previews on posts, Reels and stories.";
        }
        if (key.equals("ghost_dm_seen")) {
            return "People don't see when you read their messages. Chats you read stay unread here too.";
        }
        if (key.equals("ghost_typing")) return "People don't see \u201ctyping\u2026\u201d while you write to them.";
        if (key.equals("ghost_story_views")) {
            return "Watch stories without appearing in their viewers. Rings still turn grey for you.";
        }
        if (key.equals("show_stories_in_messages")) {
            return "Show the story tray at the top of the Messages inbox, with the story camera "
                    + "a swipe away. Needs Stories unblocked; forces Instagram's tabbed layout.";
        }
        if (key.equals("block_friends_lane")) return "Hide the Friends tab and its avatars in the Reels header.";
        if (key.equals("block_notifications")) return "Hide the notifications (heart) button in the feed header.";
        if (key.equals("block_threads_button")) {
            return "Hide the Threads shortcut in your profile header. The other header buttons stay.";
        }
        if (key.equals("nav_show_home")) {
            return "Show this icon in the navigation bar. When hidden, long-press the first icon to open these settings.";
        }
        if (key.startsWith("nav_show_")) return "Show this icon in the navigation bar.";
        return "Hide this surface in Instagram.";
    }

    // --- Landing page picker --------------------------------------------------

    private static final String[] LANDING_VALUES = {"home", "search", "direct", "profile"};
    private static final String[] LANDING_LABELS = {"Home feed", "Search", "Direct messages", "Profile"};
    private static final String[] MODE_VALUES = {"custom", "mode1", "mode2", "mode3"};
    private static final String[] MODE_LABELS = {
            "Custom composition",
            "Mode 1 • Messages / Search / Profile",
            "Mode 2 • Messages / Profile",
            "Mode 3 • Home / Messages / Search / Profile",
    };

    private static void buildDefaultModeOptions(Context context, LinearLayout group) {
        final List<View> rows = new ArrayList<>();
        final List<RadioButton> marks = new ArrayList<>();

        for (int i = 0; i < MODE_VALUES.length; i++) {
            final String value = MODE_VALUES[i];
            LinearLayout row = makeRow(context, group, MODE_LABELS[i], null);

            RadioButton mark = new RadioButton(context);
            mark.setClickable(false);
            mark.setFocusable(false);
            mark.setButtonTintList(buildStateList(PRIMARY, OUTLINE));
            row.addView(mark);
            describeAsControl(row, mark, RadioButton.class);

            rows.add(row);
            marks.add(mark);

            row.setOnClickListener(v -> {
                Config.setDefaultMode(value);
                Config.setNeedsRestart();
                String current = Config.getDefaultMode();
                for (int j = 0; j < MODE_VALUES.length; j++) {
                    marks.get(j).setChecked(MODE_VALUES[j].equals(current));
                }
            });
        }

        String current = Config.getDefaultMode();
        for (int i = 0; i < MODE_VALUES.length; i++) {
            marks.get(i).setChecked(MODE_VALUES[i].equals(current));
        }
    }

    /**
     * @param landingSync out-parameter: receives a runnable that re-checks which
     *                    options are still selectable, for the nav rows to call
     *                    when they hide or show a tab
     */
    private static void buildLandingOptions(Context context, LinearLayout group, Runnable[] landingSync) {
        final List<View> rows = new ArrayList<>();
        final List<RadioButton> marks = new ArrayList<>();

        for (int i = 0; i < LANDING_VALUES.length; i++) {
            final String value = LANDING_VALUES[i];
            LinearLayout row = makeRow(context, group, LANDING_LABELS[i], null);

            RadioButton mark = new RadioButton(context);
            mark.setClickable(false);
            mark.setFocusable(false);
            mark.setButtonTintList(buildStateList(PRIMARY, OUTLINE));
            row.addView(mark);
            describeAsControl(row, mark, RadioButton.class);

            rows.add(row);
            marks.add(mark);

            row.setOnClickListener(v -> {
                if (!Config.isLandingAvailable(value)) return;
                Config.setLandingPage(value);
                Config.setNeedsRestart();
                if (landingSync[0] != null) landingSync[0].run();
            });
        }

        // A surface whose nav icon is hidden is not a landing page you can choose:
        // it would hand back exactly what was hidden, and under the permanent lock
        // the picker was the one way left to reach a frozen surface (issue #116).
        landingSync[0] = () -> {
            String current = Config.getLandingPage();
            for (int i = 0; i < LANDING_VALUES.length; i++) {
                boolean available = Config.isLandingAvailable(LANDING_VALUES[i]);
                View row = rows.get(i);
                row.setEnabled(available);
                row.setAlpha(available ? 1f : 0.38f);
                marks.get(i).setChecked(available && LANDING_VALUES[i].equals(current));
            }
        };
        landingSync[0].run();
    }

    // --- Type, shape and control helpers --------------------------------------

    /** The page headline: large, tight-tracked, medium weight. */
    public static void headline(TextView view) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f);
        view.setTextColor(ON_SURFACE);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setLetterSpacing(-0.02f);
    }

    /** A card or dialog title. */
    public static void titleLarge(TextView view) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        view.setTextColor(ON_SURFACE);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setLetterSpacing(-0.01f);
    }

    /** Supporting text. */
    public static void body(TextView view) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        view.setTextColor(ON_SURFACE_VARIANT);
        view.setLineSpacing(0f, 1.15f);
    }

    public static int statusBarHeight(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id == 0 ? 0 : context.getResources().getDimensionPixelSize(id);
    }

    public static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable roundedRect(int color, float radiusDp, Context context) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    /** Per-corner variant, for the connected list groups. */
    public static GradientDrawable roundedRect(int color, Context context,
                                               float topLeftDp, float topRightDp,
                                               float bottomRightDp, float bottomLeftDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float tl = dp(context, topLeftDp);
        float tr = dp(context, topRightDp);
        float br = dp(context, bottomRightDp);
        float bl = dp(context, bottomLeftDp);
        drawable.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        return drawable;
    }

    /** A transparent pill with a hairline border, for low-emphasis buttons. */
    public static Drawable outlined(Context context, int strokeColor) {
        GradientDrawable shape = roundedRect(Color.TRANSPARENT, CORNER_FULL, context);
        shape.setStroke(dp(context, 1), strokeColor);
        return ripple(RIPPLE, shape);
    }

    public static Drawable ripple(int color, Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(color), content, null);
    }

    public static ColorStateList buildStateList(int checkedColor, int uncheckedColor) {
        int[][] states = {
                new int[]{android.R.attr.state_checked},
                new int[]{},
        };
        int[] colors = {checkedColor, uncheckedColor};
        return new ColorStateList(states, colors);
    }

    /** A pill button. Expressive metrics: 52dp tall, generous horizontal padding. */
    public static Button makeButton(Context context, String text, int bgColor, int textColor, boolean filled) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(textColor);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setLetterSpacing(0f);
        button.setMinHeight(dp(context, 52));
        button.setMinimumHeight(dp(context, 52));
        button.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        button.setStateListAnimator(null);
        button.setBackground(filled
                ? ripple(RIPPLE, roundedRect(bgColor, CORNER_FULL, context))
                : ripple(RIPPLE, roundedRect(Color.TRANSPARENT, CORNER_FULL, context)));
        return button;
    }

    public static View makeDivider(Context context, int color) {
        View divider = new View(context);
        divider.setBackgroundColor(color);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1)));
        return divider;
    }
}
