package net.manciotech.scorreggine;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import com.google.android.libraries.ads.mobile.sdk.MobileAds;
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize;
import com.google.android.libraries.ads.mobile.sdk.banner.AdView;
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd;
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRefreshCallback;
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest;
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback;
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest;
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError;
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError;
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration;
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig;
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd;
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import java.util.List;

final class Monetization {
    private static final int BUTTON_BROWN = 0xff5d3a26;
    private static final int DIALOG_CREAM = 0xfffff6e5;
    private static final int MINT = 0xff7ee8c0;
    private static final int INTERSTITIAL_FARTS = 8;
    private static final long INTERSTITIAL_INTERVAL_MS = 5 * 60_000;
    // Loaded interstitials expire after an hour.
    private static final long INTERSTITIAL_MAX_AGE_MS = 55 * 60_000;
    private static final String LAST_INTERSTITIAL = "lastInterstitial";

    /** Set by the smoke test so store screenshots contain no ads. */
    static volatile boolean adsDisabled;

    private final Activity activity;
    private final SharedPreferences preferences;
    private final PlayBilling billing;
    private final ConsentInformation consent;
    private final LinearLayout toolbar;
    private final Button noAds;
    private final Button privacy;
    private final FrameLayout banner;
    private PlayBilling.Entitlement entitlement = PlayBilling.Entitlement.UNKNOWN;
    private AdView adView;
    private AlertDialog purchases;
    private int adWidthDp;
    private boolean adLoaded;
    private long nextBannerRequest;
    private final Runnable retryBanner = this::updateAds;
    private boolean initialized;
    private boolean initializing;
    private boolean consentRequested;
    private boolean handlingConsent;
    private boolean resumed;
    private boolean closed;
    private InterstitialAd interstitial;
    private boolean interstitialLoading;
    private boolean interstitialShowing;
    private long interstitialLoadedAt;
    private long nextInterstitialRequest;
    private int fartsHeard;

    Monetization(Activity activity) {
        this.activity = activity;
        preferences = activity.getSharedPreferences("ads", Context.MODE_PRIVATE);
        toolbar = new LinearLayout(activity);
        toolbar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), dp(6), dp(8), dp(6));
        noAds = button(activity.getString(R.string.remove_ads));
        privacy = button(activity.getString(R.string.ad_privacy));
        privacy.setVisibility(View.GONE);
        LinearLayout.LayoutParams privacyParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        privacyParams.setMarginEnd(dp(6));
        toolbar.addView(privacy, privacyParams);
        toolbar.addView(noAds, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        noAds.setOnClickListener(view -> showPurchaseOptions());
        privacy.setOnClickListener(view -> showPrivacyOptions());

        banner = new FrameLayout(activity);
        banner.setVisibility(View.GONE);
        banner.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0));
        toolbar.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) updateAds();
        });

        consent = UserMessagingPlatform.getConsentInformation(activity);
        billing = new PlayBilling(activity, this::updateEntitlement, this::message);
    }

    View toolbar() {
        return toolbar;
    }

    View banner() {
        return banner;
    }

    void resume() {
        resumed = true;
        billing.refresh(false);
        updateAds();
    }

    void pause() {
        resumed = false;
        banner.setVisibility(View.GONE);
    }

    private void updateEntitlement(PlayBilling.Entitlement newEntitlement) {
        entitlement = newEntitlement;
        noAds.setText(isPaid() ? activity.getString(R.string.ads_removed) : activity.getString(R.string.remove_ads));
        if (isPaid() && purchases != null) purchases.dismiss();
        updateAds();
    }

    private boolean isPaid() {
        return entitlement == PlayBilling.Entitlement.FOREVER || entitlement == PlayBilling.Entitlement.MONTHLY;
    }

    private void updateAds() {
        if (closed) return;
        if (adsDisabled || entitlement != PlayBilling.Entitlement.FREE || BuildConfig.ADMOB_BANNER_ID.isEmpty()) {
            interstitial = null;
            removeBanner();
            return;
        }
        if (!resumed) {
            banner.setVisibility(View.GONE);
            return;
        }
        if (!consentRequested) {
            requestConsent();
            return;
        }
        if (handlingConsent || !consent.canRequestAds()) {
            interstitial = null;
            removeBanner();
            return;
        }
        if (!initialized) {
            initializeAds();
            return;
        }
        loadInterstitial();

        int width = (int) (toolbar.getWidth() / activity.getResources().getDisplayMetrics().density);
        if (width <= 0) return;
        if (adView == null || width != adWidthDp) {
            long remaining = nextBannerRequest - SystemClock.uptimeMillis();
            if (remaining > 0) {
                toolbar.removeCallbacks(retryBanner);
                toolbar.postDelayed(retryBanner, remaining);
                return;
            }
            loadBanner(width);
        }
        banner.setVisibility(adLoaded ? View.VISIBLE : View.GONE);
    }

    private void requestConsent() {
        consentRequested = true;
        handlingConsent = true;
        consent.requestConsentInfoUpdate(activity, new ConsentRequestParameters.Builder().build(),
                () -> {
                    if (closed) return;
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity, error -> consentComplete());
                },
                error -> consentComplete());
    }

    private void showPrivacyOptions() {
        handlingConsent = true;
        removeBanner();
        UserMessagingPlatform.showPrivacyOptionsForm(activity, error -> {
            if (error != null && !closed) message(activity.getString(R.string.privacy_error));
            consentComplete();
        });
    }

    private void consentComplete() {
        if (closed) return;
        handlingConsent = false;
        privacy.setVisibility(consent.getPrivacyOptionsRequirementStatus() ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED ? View.VISIBLE : View.GONE);
        updateAds();
    }

    private void initializeAds() {
        if (initializing) return;
        initializing = true;
        // The app is rated for everyone, so its ads must be too.
        RequestConfiguration everyone = new RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_G)
                .build();
        new Thread(() -> MobileAds.initialize(
                activity.getApplicationContext(),
                new InitializationConfig.Builder(BuildConfig.ADMOB_APP_ID).setRequestConfiguration(everyone).build(),
                status -> activity.runOnUiThread(() -> {
                    if (closed) return;
                    initialized = true;
                    updateAds();
                })), "ScorreggineAdsInit").start();
    }

    private void loadBanner(int width) {
        removeBanner();
        adWidthDp = width;
        AdSize size = AdSize.getLargeAnchoredAdaptiveBannerAdSize(activity, width);
        if (size.getWidth() > width) return;
        AdView next = new AdView(activity);
        adView = next;
        banner.addView(next, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        banner.getLayoutParams().height = size.getHeightInPixels(activity);
        next.loadAd(new BannerAdRequest.Builder(BuildConfig.ADMOB_BANNER_ID, size).build(),
                new AdLoadCallback<BannerAd>() {
                    @Override
                    public void onAdLoaded(BannerAd ad) {
                        ad.setBannerAdRefreshCallback(new BannerAdRefreshCallback() {
                            @Override
                            public void onAdRefreshed() {
                                activity.runOnUiThread(() -> bannerLoaded(next));
                            }

                            @Override
                            public void onAdFailedToRefresh(LoadAdError error) {
                                activity.runOnUiThread(() -> bannerFailed(next, error));
                            }
                        });
                        activity.runOnUiThread(() -> bannerLoaded(next));
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError error) {
                        activity.runOnUiThread(() -> bannerFailed(next, error));
                    }
                });
    }

    private void bannerLoaded(AdView next) {
        if (closed || adView != next) return;
        nextBannerRequest = 0;
        adLoaded = true;
        updateAds();
    }

    private void bannerFailed(AdView next, LoadAdError error) {
        if (closed || adView != next) return;
        Log.w("ScorreggineAds", "Banner load failed: " + error);
        nextBannerRequest = SystemClock.uptimeMillis() + 30_000;
        removeBanner();
        updateAds();
    }

    private void removeBanner() {
        adLoaded = false;
        banner.setVisibility(View.GONE);
        if (adView == null) return;
        banner.removeView(adView);
        adView.destroy();
        adView = null;
    }

    private boolean interstitialsAllowed() {
        return !closed && !adsDisabled && initialized && !handlingConsent
                && entitlement == PlayBilling.Entitlement.FREE
                && !BuildConfig.ADMOB_INTERSTITIAL_ID.isEmpty() && consent.canRequestAds();
    }

    private void loadInterstitial() {
        if (!interstitialsAllowed() || interstitialLoading || interstitialShowing) return;
        long now = SystemClock.elapsedRealtime();
        if (interstitial != null && now - interstitialLoadedAt < INTERSTITIAL_MAX_AGE_MS) return;
        interstitial = null;
        if (now < nextInterstitialRequest) return;
        interstitialLoading = true;
        InterstitialAd.load(new AdRequest.Builder(BuildConfig.ADMOB_INTERSTITIAL_ID).build(),
                new AdLoadCallback<InterstitialAd>() {
                    @Override
                    public void onAdLoaded(InterstitialAd ad) {
                        activity.runOnUiThread(() -> {
                            interstitialLoading = false;
                            if (!interstitialsAllowed()) return;
                            interstitial = ad;
                            interstitialLoadedAt = SystemClock.elapsedRealtime();
                        });
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError error) {
                        Log.w("ScorreggineAds", "Interstitial load failed: " + error);
                        activity.runOnUiThread(() -> {
                            interstitialLoading = false;
                            nextInterstitialRequest = SystemClock.elapsedRealtime() + 60_000;
                        });
                    }
                });
    }

    /** Called when the farts have ended by themselves: the only moment a full-screen ad may appear. */
    void fartsEnded(int played) {
        fartsHeard += played;
        // Without window focus a dialog is open: exit, language, purchases or consent.
        if (fartsHeard < INTERSTITIAL_FARTS || !resumed || !activity.hasWindowFocus()
                || interstitialShowing || !interstitialsAllowed()) return;
        long now = System.currentTimeMillis();
        long last = preferences.getLong(LAST_INTERSTITIAL, 0);
        if (last <= now && now - last < INTERSTITIAL_INTERVAL_MS) return;
        InterstitialAd ad = interstitial;
        if (ad == null || SystemClock.elapsedRealtime() - interstitialLoadedAt >= INTERSTITIAL_MAX_AGE_MS) {
            loadInterstitial();
            return;
        }
        interstitial = null;
        interstitialShowing = true;
        fartsHeard = 0;
        preferences.edit().putLong(LAST_INTERSTITIAL, now).apply();
        ad.setAdEventCallback(new InterstitialAdEventCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                activity.runOnUiThread(Monetization.this::interstitialFinished);
            }

            @Override
            public void onAdFailedToShowFullScreenContent(FullScreenContentError error) {
                Log.w("ScorreggineAds", "Interstitial show failed: " + error);
                activity.runOnUiThread(Monetization.this::interstitialFinished);
            }
        });
        ad.show(activity);
    }

    private void interstitialFinished() {
        interstitialShowing = false;
        updateAds();
    }

    private void showPurchaseOptions() {
        if (isPaid() || !billing.configured()) {
            presentOffers(List.of());
            return;
        }
        noAds.setEnabled(false);
        billing.loadOffers(offers -> {
            noAds.setEnabled(true);
            if (resumed) presentOffers(offers);
        });
    }

    private void presentOffers(List<PlayBilling.Offer> offers) {
        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(24), dp(12), dp(24), dp(8));
        if (!isPaid()) {
            for (PlayBilling.Offer offer : offers) {
                String label = offer.subscription()
                        ? activity.getString(R.string.monthly_offer, offer.price())
                        : activity.getString(R.string.one_time_offer, offer.price());
                addPurchaseButton(options, label, true, () -> confirmPurchase(offer));
            }
        }
        if (entitlement == PlayBilling.Entitlement.MONTHLY) {
            addPurchaseButton(options, activity.getString(R.string.manage_subscription), false, this::manageSubscription);
        }
        addPurchaseButton(options, activity.getString(R.string.restore_purchases), false, () -> billing.refresh(true));

        String title;
        if (isPaid()) title = activity.getString(R.string.ads_removed);
        else if (offers.isEmpty()) title = activity.getString(R.string.purchases_unavailable);
        else title = activity.getString(R.string.remove_ads);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(options);
        purchases = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton(activity.getString(R.string.close), null)
                .show();
        stylePurchaseDialog(purchases);
    }

    private void addPurchaseButton(LinearLayout options, String label, boolean purchase, Runnable action) {
        Button button = button(label);
        if (purchase) styleButton(button, true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        options.addView(button, params);
        button.setOnClickListener(view -> {
            purchases.dismiss();
            action.run();
        });
    }

    private void confirmPurchase(PlayBilling.Offer offer) {
        String terms = offer.subscription()
                ? activity.getString(R.string.monthly_terms, offer.price())
                : activity.getString(R.string.one_time_terms, offer.price());
        purchases = new AlertDialog.Builder(activity)
                .setTitle(offer.subscription() ? activity.getString(R.string.monthly_subscription) : activity.getString(R.string.one_time_purchase))
                .setMessage(terms + "\n\n" + activity.getString(R.string.verify_payment))
                .setNegativeButton(activity.getString(R.string.cancel), null)
                .setPositiveButton(activity.getString(R.string.continue_play), (dialog, which) -> {
                    if (!isPaid()) billing.purchase(offer);
                })
                .show();
        stylePurchaseDialog(purchases);
        styleButton(purchases.getButton(AlertDialog.BUTTON_POSITIVE), true);
    }

    private void stylePurchaseDialog(AlertDialog dialog) {
        dialog.getWindow().setBackgroundDrawable(roundedBackground(DIALOG_CREAM, 16));
    }

    private void manageSubscription() {
        Uri url = Uri.parse("https://play.google.com/store/account/subscriptions").buildUpon()
                .appendQueryParameter("sku", PlayBilling.MONTHLY)
                .appendQueryParameter("package", activity.getPackageName())
                .build();
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, url));
        } catch (ActivityNotFoundException error) {
            message(activity.getString(R.string.open_play_manage));
        }
    }

    private Button button(String label) {
        Button button = new Button(activity);
        styleButton(button, false);
        button.setMinHeight(dp(48));
        button.setText(label);
        button.setAllCaps(false);
        return button;
    }

    private void styleButton(Button button, boolean purchase) {
        GradientDrawable background = roundedBackground(BUTTON_BROWN, 12);
        if (purchase) background.setStroke(dp(1), MINT);
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), background, null));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setTextColor(0xfffff6e5);
    }

    private GradientDrawable roundedBackground(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private void message(String text) {
        if (resumed && !closed) Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }

    void close() {
        closed = true;
        interstitial = null;
        if (purchases != null) purchases.dismiss();
        toolbar.removeCallbacks(retryBanner);
        removeBanner();
        billing.close();
    }
}
