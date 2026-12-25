package net.manciotech.scorreggine;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ThreadLocalRandom;

public final class MainActivity extends Activity {
    private static final Uri PRIVACY_POLICY = Uri.parse("https://manciotech.net/apps/scorreggine/privacy");
    private static final int INK = 0xff3b2417;
    private static final int[] PALETTE = {
            0xffe53935, 0xffd81b60, 0xff8e24aa, 0xff5e35b1, 0xff3949ab, 0xff1e88e5,
            0xff039be5, 0xff00acc1, 0xff00897b, 0xff43a047, 0xff7cb342, 0xffc0ca33,
            0xfffdd835, 0xffffb300, 0xfffb8c00, 0xfff4511e, 0xff6d4c41, 0xff546e7a,
    };

    FartPlayer player;
    private Monetization monetization;
    private LinearLayout grid;
    private int columns;
    private int buttonCount;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguages.wrap(base));
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        monetization = new Monetization(this);
        player = new FartPlayer(this, monetization::fartsEnded);
        boolean landscape = getResources().getDisplayMetrics().widthPixels > getResources().getDisplayMetrics().heightPixels;
        columns = landscape ? 6 : 3;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(backgroundColor());
        root.addView(monetization.toolbar());
        root.addView(header(landscape));

        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(8), 0, dp(8), 0);
        addButton(R.id.random_fart, getString(R.string.random_fart), () -> player.playRandom());
        for (int i = 0; i < FartPlayer.FARTS.size(); i++) {
            int index = i;
            addButton(View.NO_ID, FartPlayer.FARTS.get(i).name(), () -> player.play(index));
        }
        addButton(R.id.grandpa, FartPlayer.GRANDPA, () -> player.startGrandpa());
        // The running joke of the app: this one stops nothing. Exit does.
        addButton(R.id.stop_farting, getString(R.string.stop_farting), this::refuseToStop);
        addButton(R.id.exit, getString(R.string.exit), this::exit);
        root.addView(grid, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(footer());
        root.addView(monetization.banner());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            getWindow().setStatusBarColor(INK);
            getWindow().setNavigationBarColor(INK);
        }
        setContentView(root);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(light, light);
        }
    }

    private int backgroundColor() {
        return getColor(R.color.background);
    }

    private View header(boolean landscape) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER);
        header.setPadding(dp(12), 0, dp(12), dp(6));
        ImageView mascot = new ImageView(this);
        mascot.setImageResource(R.drawable.poop);
        mascot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = dp(landscape ? 44 : 84);
        header.addView(mascot, new LinearLayout.LayoutParams(size, size));
        if (!landscape) {
            TextView title = new TextView(this);
            title.setText(R.string.app_name);
            title.setTextSize(24);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setTextColor(INK);
            title.setGravity(Gravity.CENTER);
            header.addView(title);
        }
        TextView hint = new TextView(this);
        hint.setText(R.string.tap_hint);
        hint.setGravity(Gravity.CENTER);
        hint.setTextColor(INK);
        header.addView(hint);
        return header;
    }

    private View footer() {
        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(8), 0, dp(8), 0);
        footer.addView(link(R.id.language, R.string.language, () -> AppLanguages.choose(this)),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        footer.addView(link(R.id.privacy_policy, R.string.privacy_policy, this::openPrivacyPolicy),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return footer;
    }

    private Button link(int id, int text, Runnable action) {
        Button link = new Button(this, null, android.R.attr.borderlessButtonStyle);
        link.setId(id);
        link.setText(text);
        link.setAllCaps(false);
        link.setTextColor(INK);
        link.setMinHeight(dp(48));
        link.setOnClickListener(view -> action.run());
        return link;
    }

    private void addButton(int id, String label, Runnable action) {
        if (buttonCount % columns == 0) {
            grid.addView(new LinearLayout(this),
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        }
        Button button = new Button(this);
        button.setId(id);
        button.setText(label);
        button.setAllCaps(false);
        button.setPadding(dp(6), dp(2), dp(6), dp(2));
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMaxLines(3);
        button.setStateListAnimator(null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            button.setAutoSizeTextTypeUniformWithConfiguration(9, 17, 1, TypedValue.COMPLEX_UNIT_SP);
        } else {
            button.setTextSize(13);
        }
        paint(button, buttonCount % PALETTE.length);
        button.setOnClickListener(view -> {
            // Every press picks a different colour.
            int current = (int) button.getTag();
            int step = ThreadLocalRandom.current().nextInt(1, PALETTE.length);
            paint(button, (current + step) % PALETTE.length);
            action.run();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
        params.setMargins(dp(3), dp(3), dp(3), dp(3));
        ((LinearLayout) grid.getChildAt(grid.getChildCount() - 1)).addView(button, params);
        buttonCount++;
    }

    private void paint(Button button, int color) {
        button.setTag(color);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(PALETTE[color]);
        shape.setCornerRadius(dp(18));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55ffffff), shape, null));
        // Whichever of the two has the higher contrast ratio.
        button.setTextColor(Color.luminance(PALETTE[color]) > 0.179 ? Color.BLACK : Color.WHITE);
    }

    private void refuseToStop() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.stop_reply)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** Silence comes first, the question after. */
    private void exit() {
        player.stopAll();
        new AlertDialog.Builder(this)
                .setMessage(R.string.exit_question)
                .setPositiveButton(R.string.exit, (dialog, which) -> finishAndRemoveTask())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void openPrivacyPolicy() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, PRIVACY_POLICY));
        } catch (ActivityNotFoundException failure) {
            Toast.makeText(this, R.string.privacy_error, Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        monetization.resume();
    }

    @Override
    protected void onPause() {
        monetization.pause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        player.stopAll();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        monetization.close();
        player.close();
        super.onDestroy();
    }
}
