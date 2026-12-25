package net.manciotech.scorreggine;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.LocaleList;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public final class AppSmokeTest extends Instrumentation {
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Bundle status = new Bundle();
        status.putString("id", "Scorreggine");
        status.putString("class", AppSmokeTest.class.getName());
        status.putString("test", "scorreggineOffline");
        status.putInt("numtests", 1);
        status.putInt("current", 1);
        sendStatus(1, status);
        Bundle report = new Bundle();
        try {
            verifyLanguages();
            verifyNames();
            verifyApp();
            sendStatus(0, status);
            report.putString("stream", "\nOK (1 test)\n");
        } catch (Throwable failure) {
            String trace = android.util.Log.getStackTraceString(failure);
            status.putString("stack", trace);
            sendStatus(-2, status);
            report.putString("stream", "\nFAILURES!!!\n" + trace);
        }
        finish(Activity.RESULT_OK, report);
    }

    private void verifyLanguages() {
        var context = getTargetContext();
        List<String> tags = AppLanguages.supportedTags(context);
        check(tags.size() == 86, "Expected 86 language selections, got " + tags.size());
        for (String tag : tags) {
            var configuration = new Configuration(context.getResources().getConfiguration());
            configuration.setLocales(LocaleList.forLanguageTags(tag));
            var localized = context.createConfigurationContext(configuration);
            check(localized.getString(R.string.monthly_offer, "1.99").contains("1.99"), "Broken price in " + tag);
            if (tag.startsWith("en-")) continue;
            for (int id : new int[] {R.string.random_fart, R.string.stop_farting, R.string.stop_reply,
                    R.string.exit, R.string.exit_question, R.string.tap_hint, R.string.privacy_policy,
                    R.string.remove_ads}) {
                String english = English.get(context, id);
                check(!localized.getString(id).equals(english), "Untranslated string in " + tag + ": " + english);
            }
        }
    }

    private static final class English {
        static String get(android.content.Context context, int id) {
            var configuration = new Configuration(context.getResources().getConfiguration());
            configuration.setLocales(LocaleList.forLanguageTags("en-US"));
            return context.createConfigurationContext(configuration).getString(id);
        }
    }

    private void verifyNames() {
        var names = new HashSet<String>();
        var sounds = new HashSet<Integer>();
        for (var fart : FartPlayer.FARTS) {
            check(fart.name().matches("\\p{L}+"), "Not a first name: " + fart.name());
            check(names.add(fart.name()) && sounds.add(fart.sound()), "Duplicate: " + fart.name());
        }
        for (var fart : FartPlayer.FARTS) {
            var sound = android.media.MediaPlayer.create(getTargetContext(), fart.sound());
            int real = sound.getDuration();
            sound.release();
            check(Math.abs(real - fart.millis()) < 100, fart.name() + " lasts " + real + " ms");
        }
        check(names.size() == 14, "Expected 14 farts, got " + names.size());
    }

    private MainActivity launch() {
        Intent intent = new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity activity = (MainActivity) startActivitySync(intent);
        waitForIdleSync();
        return activity;
    }

    private void verifyApp() throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            // Store screenshots are in Italian, whatever the language of the emulator.
            getTargetContext().getSystemService(android.app.LocaleManager.class)
                    .setApplicationLocales(LocaleList.forLanguageTags("it-IT"));
        }
        Monetization.adsDisabled = true;
        MainActivity activity = launch();
        SystemClock.sleep(3_000);
        List<String> labels = new ArrayList<>();
        runOnMainSync(() -> collect(activity.getWindow().getDecorView(), labels));
        for (var fart : FartPlayer.FARTS) check(labels.contains(fart.name()), "Missing button " + fart.name());
        check(labels.contains("Il nonno"), "Missing Il nonno");
        screenshot("main");

        click(activity, R.id.language);
        SystemClock.sleep(700);
        screenshot("languages");
        sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        SystemClock.sleep(500);

        click(activity, R.id.random_fart);
        click(activity, R.id.grandpa);
        check(running(activity), "Il nonno did not start");
        click(activity, R.id.exit);
        check(!running(activity), "Exit did not stop the farts");
        SystemClock.sleep(700);
        screenshot("exit");
        check(!running(activity), "Farts started again after Exit");
        sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);

        click(activity, R.id.grandpa);
        check(running(activity), "Il nonno did not restart");
        runOnMainSync(activity::finish);
        long deadline = SystemClock.uptimeMillis() + 10_000;
        while (!activity.isDestroyed() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100);
        check(activity.isDestroyed() && !running(activity), "Farts survived the app");

        // Same screen with the test banner. It needs the network, so it is only recorded.
        Monetization.adsDisabled = false;
        MainActivity withAds = launch();
        SystemClock.sleep(15_000);
        screenshot("with-ads");
        // Too few farts for a full-screen ad, then enough of them.
        runOnMainSync(() -> withAds.player.play(0));
        SystemClock.sleep(3_000);
        screenshot("after-one-fart");
        runOnMainSync(() -> {
            for (int i = 0; i < 8; i++) withAds.player.play(0);
        });
        SystemClock.sleep(6_000);
        screenshot("full-screen-ad");
        runOnMainSync(withAds::finish);
    }

    private void collect(View view, List<String> labels) {
        if (view instanceof Button button) labels.add(button.getText().toString());
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), labels);
        }
    }

    private void click(MainActivity activity, int id) {
        runOnMainSync(() -> check(activity.findViewById(id).performClick(), "Button did not react"));
        waitForIdleSync();
    }

    private boolean running(MainActivity activity) {
        boolean[] result = new boolean[1];
        runOnMainSync(() -> result[0] = activity.player.grandpaRunning());
        return result[0];
    }

    /** Uploaded by CI as an artifact; never decides the outcome of the test. */
    private void screenshot(String name) throws Exception {
        Bitmap image = getUiAutomation().takeScreenshot();
        if (image == null) return;
        File folder = getTargetContext().getExternalFilesDir("screenshots");
        try (var out = new FileOutputStream(new File(folder, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
