package com.mapbox.maps;

import android.content.Context;

/** Records the options actually passed through the production reflective call. */
public final class Snapshotter {
    public final SnapshotOverlayOptions overlay;

    public Snapshotter(Context context, MapSnapshotOptions options) {
        this(context, options, new SnapshotOverlayOptions(true, true));
    }

    public Snapshotter(Context context, MapSnapshotOptions options, SnapshotOverlayOptions overlay) {
        this.overlay = overlay;
    }
}
