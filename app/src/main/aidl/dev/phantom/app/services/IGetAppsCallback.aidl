// IGetAppsCallback.aidl
package dev.phantom.app.services;

import dev.phantom.app.util.ApplicationInfoWrapper;

interface IGetAppsCallback {
    void callback(in List<ApplicationInfoWrapper> apps);
}
