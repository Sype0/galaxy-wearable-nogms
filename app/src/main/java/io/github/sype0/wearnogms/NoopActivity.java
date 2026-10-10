package io.github.sype0.wearnogms;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;

/**
 * Invisible stand-in for GMS's wearable AccountMatchingActivity, which the Wear OS China app
 * tries to start (explicitly in com.google.android.gms) while matching Google accounts during
 * phone switching. microG has no such activity, so the start would throw and tear the
 * migration connection down. The matching itself runs over the message transport, this UI
 * was only ever a progress screen, so finishing at once is enough.
 */
public class NoopActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle extras = getIntent().getExtras();
        String tag = extras == null ? null
                : extras.getString("com.google.android.gms.wearable.node.accountmatching.ui.FragmentTag");
        Log.i("WearNoGms", "NoopActivity stands in for AccountMatchingActivity, fragment=" + tag);
        finish();
    }
}
