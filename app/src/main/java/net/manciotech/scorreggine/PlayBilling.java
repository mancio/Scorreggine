package net.manciotech.scorreggine;

import android.app.Activity;
import android.util.Base64;
import android.util.Log;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class PlayBilling {
    static final String FOREVER = "remove_ads_forever";
    static final String MONTHLY = "remove_ads_monthly";
    private static final String MONTHLY_PLAN = "monthly";

    enum Entitlement { UNKNOWN, FREE, MONTHLY, FOREVER }

    record Offer(ProductDetails product, String token, String price, boolean subscription) {}

    private final Activity activity;
    private final Consumer<Entitlement> onEntitlement;
    private final Consumer<String> onMessage;
    private final BillingClient client;
    private final PublicKey key;
    private final Set<String> acknowledgements = new HashSet<>();
    private boolean connecting;
    private boolean closed;
    private int refreshId;
    private Consumer<Boolean> waitingForConnection;

    PlayBilling(Activity activity, Consumer<Entitlement> onEntitlement, Consumer<String> onMessage) {
        this.activity = activity;
        this.onEntitlement = onEntitlement;
        this.onMessage = onMessage;
        key = loadKey(BuildConfig.PLAY_PUBLIC_KEY);
        client = key == null ? null : BillingClient.newBuilder(activity)
                .setListener((result, purchases) -> onMain(() -> purchaseUpdated(result, purchases)))
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .build();
    }

    boolean configured() {
        return client != null;
    }

    void refresh(boolean userRequested) {
        if (!configured()) {
            onEntitlement.accept(Entitlement.FREE);
            if (userRequested) unavailable();
            return;
        }
        final int requestId = ++refreshId;
        connect(ready -> {
            if (requestId != refreshId) return;
            if (!ready) {
                if (userRequested) unavailable();
                return;
            }
            PurchasesQuery query = new PurchasesQuery(requestId, userRequested);
            queryPurchases(BillingClient.ProductType.INAPP, query);
            queryPurchases(BillingClient.ProductType.SUBS, query);
        });
    }

    void loadOffers(Consumer<List<Offer>> callback) {
        connect(ready -> {
            if (!ready) {
                callback.accept(Collections.emptyList());
                return;
            }
            List<Offer> offers = new ArrayList<>();
            queryProduct(FOREVER, BillingClient.ProductType.INAPP, detail -> {
                Offer forever = oneTimeOffer(detail);
                if (forever != null) offers.add(forever);
                queryProduct(MONTHLY, BillingClient.ProductType.SUBS, subscription -> {
                    Offer monthly = monthlyOffer(subscription);
                    if (monthly != null) offers.add(monthly);
                    callback.accept(offers);
                });
            });
        });
    }

    private void connect(Consumer<Boolean> action) {
        if (closed || !configured()) {
            action.accept(false);
            return;
        }
        if (client.isReady()) {
            action.accept(true);
            return;
        }
        Consumer<Boolean> pending = waitingForConnection;
        waitingForConnection = pending == null ? action : ready -> {
            pending.accept(ready);
            action.accept(ready);
        };
        if (connecting) return;
        connecting = true;
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult result) {
                onMain(() -> {
                    if (!ok(result)) logBillingFailure("Setup", result);
                    connecting = false;
                    Consumer<Boolean> callback = waitingForConnection;
                    waitingForConnection = null;
                    if (callback != null) callback.accept(ok(result));
                });
            }

            @Override
            public void onBillingServiceDisconnected() {
                // The next request reconnects through connect().
            }
        });
    }

    private void queryPurchases(String type, PurchasesQuery query) {
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build(),
                (result, purchases) -> onMain(() -> query.add(type, result, purchases)));
    }

    private final class PurchasesQuery {
        private final int requestId;
        private final boolean userRequested;
        private final List<Purchase> purchases = new ArrayList<>();
        private int remaining = 2;
        private boolean complete = true;

        PurchasesQuery(int requestId, boolean userRequested) {
            this.requestId = requestId;
            this.userRequested = userRequested;
        }

        void add(String type, BillingResult result, List<Purchase> found) {
            if (requestId != refreshId) return;
            if (ok(result)) {
                purchases.addAll(found);
            } else if (!BillingClient.ProductType.SUBS.equals(type) ||
                    result.getResponseCode() != BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED) {
                complete = false;
            }
            if (--remaining != 0) return;

            Entitlement verified = Entitlement.FREE;
            boolean pending = false;
            boolean invalid = false;
            for (Purchase purchase : purchases) {
                Entitlement product = entitlementOf(purchase);
                if (product == Entitlement.FREE) continue;
                if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) {
                    pending = true;
                } else if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                    if (verify(purchase)) {
                        if (product.ordinal() > verified.ordinal()) verified = product;
                        acknowledge(purchase);
                    } else {
                        invalid = true;
                    }
                }
            }

            if (verified != Entitlement.FREE || (complete && !invalid)) {
                onEntitlement.accept(verified);
            }
            if (userRequested) {
                if (verified != Entitlement.FREE) onMessage.accept(activity.getString(R.string.purchase_restored));
                else if (pending) onMessage.accept(activity.getString(R.string.payment_pending));
                else if (!complete || invalid) unavailable();
                else onMessage.accept(activity.getString(R.string.no_purchases));
            }
        }
    }

    private void queryProduct(String id, String type, Consumer<ProductDetails> onProduct) {
        var product = QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(type).build();
        var params = QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(product)).build();
        client.queryProductDetailsAsync(params, (result, details) -> onMain(() -> {
            if (!ok(result)) {
                logBillingFailure("Product query for " + id, result);
                onProduct.accept(null);
                return;
            }
            var products = details.getProductDetailsList();
            for (var missing : details.getUnfetchedProductList()) {
                Log.w("ScorreggineBilling", "Product unavailable: " + id + " (" + missing.getStatusCode() + ")");
            }
            onProduct.accept(products.isEmpty() ? null : products.get(0));
        }));
    }

    private static Offer oneTimeOffer(ProductDetails product) {
        if (product == null || product.getOneTimePurchaseOfferDetailsList() == null) return null;
        for (var option : product.getOneTimePurchaseOfferDetailsList()) {
            if (option.getOfferId() == null && option.getRentalDetails() == null &&
                    option.getPreorderDetails() == null) {
                return new Offer(product, option.getOfferToken(), option.getFormattedPrice(), false);
            }
        }
        return null;
    }

    private static Offer monthlyOffer(ProductDetails product) {
        if (product == null || product.getSubscriptionOfferDetails() == null) return null;
        for (var option : product.getSubscriptionOfferDetails()) {
            var phases = option.getPricingPhases().getPricingPhaseList();
            if (!MONTHLY_PLAN.equals(option.getBasePlanId()) || option.getOfferId() != null || phases.size() != 1) continue;
            var phase = phases.get(0);
            if (phase.getRecurrenceMode() == ProductDetails.RecurrenceMode.INFINITE_RECURRING &&
                    "P1M".equals(phase.getBillingPeriod())) {
                return new Offer(product, option.getOfferToken(), phase.getFormattedPrice(), true);
            }
        }
        return null;
    }

    void purchase(Offer offer) {
        if (!configured()) {
            unavailable();
            return;
        }
        var product = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(offer.product()).setOfferToken(offer.token()).build();
        var params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
                Collections.singletonList(product)).build();
        connect(ready -> {
            if (!ready) {
                unavailable();
                return;
            }
            BillingResult result = client.launchBillingFlow(activity, params);
            if (result.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh(true);
            else if (!ok(result)) {
                logBillingFailure("Purchase flow", result);
                unavailable();
            }
        });
    }

    private void purchaseUpdated(BillingResult result, List<Purchase> purchases) {
        switch (result.getResponseCode()) {
            case BillingClient.BillingResponseCode.OK -> {
                if (purchases != null) {
                    for (Purchase purchase : purchases) {
                        Entitlement product = entitlementOf(purchase);
                        if (product == Entitlement.FREE) continue;
                        if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) {
                            onMessage.accept(activity.getString(R.string.payment_pending));
                        } else if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                            if (verify(purchase)) {
                                onEntitlement.accept(product);
                                acknowledge(purchase);
                            } else {
                                unavailable();
                            }
                        }
                    }
                }
                refresh(false);
            }
            case BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh(true);
            case BillingClient.BillingResponseCode.USER_CANCELED -> { }
            default -> unavailable();
        }
    }

    private static Entitlement entitlementOf(Purchase purchase) {
        if (purchase.getProducts().contains(FOREVER)) return Entitlement.FOREVER;
        if (purchase.getProducts().contains(MONTHLY)) return Entitlement.MONTHLY;
        return Entitlement.FREE;
    }

    private void acknowledge(Purchase purchase) {
        String token = purchase.getPurchaseToken();
        if (purchase.isAcknowledged() || !acknowledgements.add(token)) return;
        var params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build();
        client.acknowledgePurchase(params, result -> onMain(() -> acknowledgements.remove(token)));
    }

    private boolean verify(Purchase purchase) {
        if (!activity.getPackageName().equals(purchase.getPackageName())) return false;
        try {
            Signature verifier = Signature.getInstance("SHA1withRSA");
            verifier.initVerify(key);
            verifier.update(purchase.getOriginalJson().getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.decode(purchase.getSignature(), Base64.DEFAULT));
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            return false;
        }
    }

    private static PublicKey loadKey(String encoded) {
        if (encoded.isEmpty()) return null;
        try {
            var spec = new X509EncodedKeySpec(Base64.decode(encoded, Base64.DEFAULT));
            return KeyFactory.getInstance("RSA").generatePublic(spec);
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            return null;
        }
    }

    private void unavailable() {
        onMessage.accept(activity.getString(R.string.billing_unavailable));
    }

    private static void logBillingFailure(String operation, BillingResult result) {
        Log.w("ScorreggineBilling", operation + ": " + result.getResponseCode() + " " + result.getDebugMessage());
    }

    private static boolean ok(BillingResult result) {
        return result.getResponseCode() == BillingClient.BillingResponseCode.OK;
    }

    private void onMain(Runnable action) {
        activity.runOnUiThread(() -> {
            if (!closed) action.run();
        });
    }

    void close() {
        closed = true;
        waitingForConnection = null;
        if (client != null) client.endConnection();
    }
}
