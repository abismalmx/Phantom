// IPhantomPrivilegedService.aidl
package dev.phantom.app.privilege;

// Runs inside a Shizuku UserService under shell (UID 2000) privileges.
// No root required; every operation degrades gracefully when Shizuku
// is unavailable.
interface IPhantomPrivilegedService {
    // AppOps hardening: mode uses AppOpsManager constants (0=allowed, 1=ignored, 2=errored)
    boolean setAppOp(String packageName, int userId, String op, int mode);
    int getAppOp(String packageName, int userId, String op);
    // Component hardening: pm disable-user / enable per user
    boolean setComponentEnabled(String packageName, String componentName, int userId, boolean enabled);
    // Packages with running processes in the given user
    List<String> getRunningPackages(int userId);
    void exit();
}
