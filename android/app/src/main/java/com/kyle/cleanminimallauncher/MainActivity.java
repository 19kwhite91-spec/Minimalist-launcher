package com.kyle.cleanminimallauncher;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

/**
 * NOTE: `npx cap add android` generates its own MainActivity.java in this
 * package. Replace its contents with this file (the only change from stock
 * Capacitor is registering LauncherAppsPlugin), or just add the
 * registerPlugin line to the generated one.
 */
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(LauncherAppsPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
