// IShelterService.aidl
package dev.phantom.app.services;

import android.content.pm.ApplicationInfo;

import dev.phantom.app.services.IAppInstallCallback;
import dev.phantom.app.services.IGetAppsCallback;
import dev.phantom.app.services.ILoadIconCallback;
import dev.phantom.app.services.IStartActivityProxy;
import dev.phantom.app.util.ApplicationInfoWrapper;
import dev.phantom.app.util.UriForwardProxy;

interface IShelterService {
    void ping();
    // Returns the cross-profile auth key. Only callable by our own package
    // (enforced server-side); used once by the main profile after binding.
    String getAuthKey();
    void stopShelterService(boolean kill);
    void getApps(IGetAppsCallback callback, boolean showAll);
    void loadIcon(in ApplicationInfoWrapper info, ILoadIconCallback callback);
    void installApp(in ApplicationInfoWrapper app, IAppInstallCallback callback);
    void installApk(in UriForwardProxy uri, IAppInstallCallback callback);
    void uninstallApp(in ApplicationInfoWrapper app, IAppInstallCallback callback);
    void freezeApp(in ApplicationInfoWrapper app);
    void unfreezeApp(in ApplicationInfoWrapper app);
    boolean hasUsageStatsPermission();
    boolean hasSystemAlertPermission();
    boolean hasAllFileAccessPermission();
    List<String> getCrossProfileWidgetProviders();
    boolean setCrossProfileWidgetProviderEnabled(String pkgName, boolean enabled);
    void setStartActivityProxy(in IStartActivityProxy proxy);
    List<String> getCrossProfilePackages();
    void setCrossProfilePackages(in List<String> packages);
    // User id of the profile this service runs in (for Shizuku AppOps targeting)
    int getProfileUserId();
    // Packages implementing android.net.VpnService in this profile
    List<String> getVpnPackages();
    // Installed community VPN clients whose signing certificate matches the pinned digest
    List<String> getVerifiedCommunityVpns();
    // True when the work profile has a separate lock challenge configured
    boolean isSeparateWorkLockConfigured();
    // Safe open-source keyboards (HeliBoard / FlorisBoard) available in this profile
    List<String> getInstalledSafeImes();
    // True when the permitted-input-methods policy is currently enforced
    boolean isSafeImeRestricted();
    // True when Always-On VPN + lockdown is configured in this profile
    boolean isVpnLockdownActive();
    // True when Work Profile Phantom holds All-Files-Access / storage write permission
    boolean isWorkStorageManagerGranted();
    // Synchronously strips EXIF/GPS/container metadata from Work Profile gallery photos & videos
    int sanitizeWorkGalleryNow();
    // Temporary permissions (Profile Owner, work profile only). All callers must
    // be Phantom itself; enforced server-side via enforceCallerIsSelf().
    void setTempPermsConfig(boolean enabled, int durationMinutes);
    String getTempPermsSnapshotJson();
    void markPermissionPermanent(String packageName, String permission, boolean permanent);
    void grantPermissionTemporarily(String packageName, String permission, int durationMinutes);
    void revokePermissionNow(String packageName, String permission);
}
