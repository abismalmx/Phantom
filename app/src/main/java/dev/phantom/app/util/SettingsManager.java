package dev.phantom.app.util;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import dev.phantom.app.security.policy.PolicyFlags;
import dev.phantom.app.security.policy.PolicyHardeningManager;
import dev.phantom.app.services.PaymentStubService;
import dev.phantom.app.ui.DummyActivity;

import java.util.Map;

public class SettingsManager {
    private static SettingsManager sInstance = null;

    public static void initialize(Context context) {
        sInstance = new SettingsManager(context);
    }

    public static SettingsManager getInstance() {
        return sInstance;
    }

    private LocalStorageManager mStorage = LocalStorageManager.getInstance();
    private Context mContext;

    private SettingsManager(Context context) {
        mContext = context;
    }

    private void syncSettingsToProfileBool(String name, boolean value) {
        Intent intent = new Intent(DummyActivity.SYNCHRONIZE_PREFERENCE);
        intent.putExtra("name", name);
        intent.putExtra("boolean", value);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Utility.transferIntentToProfile(mContext, intent);
        mContext.startActivity(intent);
    }

    private void syncSettingsToProfileInt(String name, int value) {
        Intent intent = new Intent(DummyActivity.SYNCHRONIZE_PREFERENCE);
        intent.putExtra("name", name);
        intent.putExtra("int", value);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Utility.transferIntentToProfile(mContext, intent);
        mContext.startActivity(intent);
    }

    // String lists travel as their joined raw value; the receiving side stores
    // the string and getStringList() splits it again.
    public void syncSettingsToProfileString(String name, String value) {
        Intent intent = new Intent(DummyActivity.SYNCHRONIZE_PREFERENCE);
        intent.putExtra("name", name);
        intent.putExtra("string", value);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Utility.transferIntentToProfile(mContext, intent);
        mContext.startActivity(intent);
    }

    // Push every persisted policy preference to a (possibly recreated) work
    // profile in ONE signed intent. A burst of separate intents gets most of
    // its launches cancelled by the cross-profile forwarder, which left the
    // profile with only some policies. Boolean/String extras are covered by
    // the canonical HMAC, so the batch is authenticated as a whole.
    public boolean syncPolicyPrefsToProfile() {
        LocalStorageManager storage = LocalStorageManager.getInstance();
        try {
            Intent intent = new Intent(DummyActivity.SYNCHRONIZE_PREFERENCE);
            intent.putExtra("policy_batch", true);
            for (Map.Entry<String, Boolean> entry : PolicyFlags.defaults().entrySet()) {
                intent.putExtra("pol_" + entry.getKey(),
                        storage.getBoolean(entry.getKey(), entry.getValue()));
            }
            intent.putExtra("pol_" + PolicyFlags.PREF_FILE_SANITIZER,
                    storage.getBoolean(PolicyFlags.PREF_FILE_SANITIZER, true));
            intent.putExtra("pol_" + PolicyFlags.PREF_GALLERY_SANITIZER,
                    storage.getBoolean(PolicyFlags.PREF_GALLERY_SANITIZER, true));
            intent.putExtra("pol_" + LocalStorageManager.PREF_ALLOW_EXTERNAL_SHORTCUTS,
                    storage.getBoolean(LocalStorageManager.PREF_ALLOW_EXTERNAL_SHORTCUTS, true));
            String vpnMode = storage.getString(PolicyFlags.PREF_VPN_MODE);
            if (vpnMode != null) intent.putExtra("pols_" + PolicyFlags.PREF_VPN_MODE, vpnMode);
            String vpnPackage = storage.getString(PolicyFlags.PREF_VPN_PACKAGE);
            if (vpnPackage != null) intent.putExtra("pols_" + PolicyFlags.PREF_VPN_PACKAGE, vpnPackage);
            String decoys = storage.getString(LocalStorageManager.PREF_DECOY_VISIBLE_LIST);
            if (decoys != null) {
                intent.putExtra("pols_" + LocalStorageManager.PREF_DECOY_VISIBLE_LIST, decoys);
            }
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Utility.transferIntentToProfile(mContext, intent);
            mContext.startActivity(intent);
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    // Enforce all settings
    public void applyAll() {
        applyCrossProfileFileChooser();
        applyPaymentStub();
    }

    // Read and apply the enabled state of the cross profile file chooser.
    // Zero-Bridge mode forces the provider off until the mode is explicitly disabled.
    public void applyCrossProfileFileChooser() {
        boolean enabled = PolicyHardeningManager.currentFlags(mContext).getDocumentsProviderEnabled();
        mContext.getPackageManager().setComponentEnabledSetting(
                new ComponentName(mContext, CrossProfileDocumentsProvider.class),
                enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }

    // Set the enabled state of the cross profile file chooser
    public void setCrossProfileFileChooserEnabled(boolean enabled) {
        mStorage.setBoolean(LocalStorageManager.PREF_CROSS_PROFILE_FILE_CHOOSER, enabled);
        applyCrossProfileFileChooser();
        syncSettingsToProfileBool(LocalStorageManager.PREF_CROSS_PROFILE_FILE_CHOOSER, enabled);
    }

    // Get the enabled state of the cross profile file chooser
    public boolean getCrossProfileFileChooserEnabled() {
        return mStorage.getBoolean(LocalStorageManager.PREF_CROSS_PROFILE_FILE_CHOOSER);
    }

    // Set the blocked state of cross-profile contacts searching
    public void setBlockContactsSearchingEnabled(boolean enabled) {
        mStorage.setBoolean(LocalStorageManager.PREF_BLOCK_CONTACTS_SEARCHING, enabled);
        syncSettingsToProfileBool(LocalStorageManager.PREF_BLOCK_CONTACTS_SEARCHING, enabled);
    }

    // Get the blocked state of cross-profile contacts searching
    public boolean getBlockContactsSearchingEnabled() {
        return mStorage.getBoolean(LocalStorageManager.PREF_BLOCK_CONTACTS_SEARCHING);
    }

    // Set the enabled state of the auto freeze service
    // This does NOT need to be synchronized nor applied across profile
    public void setAutoFreezeServiceEnabled(boolean enabled) {
        mStorage.setBoolean(LocalStorageManager.PREF_AUTO_FREEZE_SERVICE, enabled);
    }

    // Get the enabled state of the auto freeze service
    public boolean getAutoFreezeServiceEnabled() {
        return mStorage.getBoolean(LocalStorageManager.PREF_AUTO_FREEZE_SERVICE);
    }

    // Set the delay for auto freeze service (in seconds)
    public void setAutoFreezeDelay(int seconds) {
        mStorage.setInt(LocalStorageManager.PREF_AUTO_FREEZE_DELAY, seconds);
        syncSettingsToProfileInt(LocalStorageManager.PREF_AUTO_FREEZE_DELAY, seconds);
    }

    // Get the delay for auto freeze service
    public int getAutoFreezeDelay() {
        int ret = mStorage.getInt(LocalStorageManager.PREF_AUTO_FREEZE_DELAY);
        if (ret == Integer.MIN_VALUE) {
            // Default delay is 0 seconds
            ret = 0;
        }
        return ret;
    }

    // Set the enabled state of "skip foreground"
    public void setSkipForegroundEnabled(boolean enabled) {
        mStorage.setBoolean(LocalStorageManager.PREF_DONT_FREEZE_FOREGROUND, enabled);
        syncSettingsToProfileBool(LocalStorageManager.PREF_DONT_FREEZE_FOREGROUND, enabled);
    }

    // Get the enabled state of "skip foreground"
    public boolean getSkipForegroundEnabled() {
        return mStorage.getBoolean(LocalStorageManager.PREF_DONT_FREEZE_FOREGROUND);
    }

    public boolean getPaymentStubEnabled() {
        return mStorage.getBoolean(LocalStorageManager.PREF_PAYMENT_STUB);
    }

    public void setPaymentStubEnabled(boolean enabled) {
        mStorage.setBoolean(LocalStorageManager.PREF_PAYMENT_STUB, enabled);
        applyPaymentStub();
    }

    // Enable / disable the payment stub component based on settings in local storage
    public void applyPaymentStub() {
        boolean enabled = mStorage.getBoolean(LocalStorageManager.PREF_PAYMENT_STUB);
        mContext.getPackageManager().setComponentEnabledSetting(
                new ComponentName(mContext, PaymentStubService.class),
                enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }
}
