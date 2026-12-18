// ILoadIconCallback.aidl
package dev.phantom.app.services;

import android.graphics.Bitmap;

interface ILoadIconCallback {
    void callback(in Bitmap icon);
}
