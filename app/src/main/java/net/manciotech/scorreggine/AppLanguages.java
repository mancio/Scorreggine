package net.manciotech.scorreggine;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.os.LocaleList;

import org.xmlpull.v1.XmlPullParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class AppLanguages {
    private static final String PREFERENCES = "language_preferences";
    private static final String KEY = "language_tag";
    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    private AppLanguages() {}

    static Context wrap(Context base) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base;
        String tag = savedTag(base);
        if (tag.isEmpty()) return base;
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocales(LocaleList.forLanguageTags(tag));
        return base.createConfigurationContext(configuration);
    }

    static String effectiveTag(Context context) {
        List<String> tags = supportedTags(context);
        LocaleList current = context.getResources().getConfiguration().getLocales();
        for (int i = 0; i < current.size(); ++i) {
            Locale locale = current.get(i);
            for (String tag : tags) {
                String candidate = Locale.forLanguageTag(tag).getLanguage();
                if (candidate.equals(locale.getLanguage()) || (candidate.equals("no") && locale.getLanguage().equals("nb"))) return locale.toLanguageTag();
            }
        }
        return "en-US";
    }

    static void choose(Activity activity) {
        List<String> tags = supportedTags(activity);
        tags.sort(Comparator.comparing(AppLanguages::nativeName, String.CASE_INSENSITIVE_ORDER));
        tags.add(0, "");
        String current = selectedTag(activity);
        String[] labels = new String[tags.size()];
        labels[0] = activity.getString(R.string.system_language);
        for (int index = 1; index < labels.length; ++index) labels[index] = nativeName(tags.get(index));
        int checked = tags.indexOf(current);
        new AlertDialog.Builder(activity)
                .setTitle(R.string.language)
                .setSingleChoiceItems(labels, checked, (dialog, position) -> {
                    dialog.dismiss();
                    String tag = tags.get(position);
                    if (!tag.equals(current)) select(activity, tag);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static String nativeName(String tag) {
        Locale locale = Locale.forLanguageTag(tag);
        String name = locale.getDisplayLanguage(locale);
        String region = locale.getDisplayCountry(locale);
        return region.isEmpty() ? name : name + " (" + region + ")";
    }

    static List<String> supportedTags(Context context) {
        List<String> tags = new ArrayList<>();
        try (XmlResourceParser parser = context.getResources().getXml(R.xml.locale_config)) {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.getEventType() == XmlPullParser.START_TAG && "locale".equals(parser.getName())) {
                    String tag = parser.getAttributeValue(ANDROID_NS, "name");
                    if (tag != null) tags.add(tag);
                }
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Could not load supported languages", failure);
        }
        return tags;
    }

    static String selectedTag(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleList locale = context.getSystemService(LocaleManager.class).getApplicationLocales();
            return locale.isEmpty() ? "" : locale.get(0).toLanguageTag();
        }
        return savedTag(context);
    }

    private static String savedTag(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(KEY, "");
    }

    static void select(Activity activity, String tag) {
        if (!tag.isEmpty() && !supportedTags(activity).contains(tag)) throw new IllegalArgumentException("Unsupported language");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager.class).setApplicationLocales(LocaleList.forLanguageTags(tag));
        } else {
            activity.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply();
            activity.recreate();
        }
    }
}
