// IFileShuttleServiceCallback.aidl
package dev.phantom.app.services;

import dev.phantom.app.services.IFileShuttleService;

interface IFileShuttleServiceCallback {
    void callback(in IFileShuttleService service);
}
