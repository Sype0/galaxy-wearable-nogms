package io.github.sype0.wearnogms;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.VersionedPackage;

import java.util.Iterator;
import java.util.List;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * Makes Galaxy Wearable and its Wear OS watch plugin behave as on a phone without
 * Google Play services, so they install and use the Wear OS China companion
 * (com.google.android.wearable.app.cn), which carries its own Bluetooth transport.
 *
 * Verified against Galaxy Wearable 2.2.72.26092361 and Galaxy Watch Manager 2.2.11.26071051:
 *  - GoogleRequirementUtils.isChinaEdition(): on non-Samsung phones = !GMS installed/enabled
 *  - BluetoothUuidUtil.checkDeviceRegion(): phoneChina XOR watchChinaUuid -> WEAR_OS_NOT_SUPPORTED_PHONE
 *  - Google's wear companion SDK (Nw.a): China = GMS result SERVICE_MISSING(1) or SERVICE_INVALID(9)
 *  - WearableClient binds to the China app whenever it is installed with a Google signature.
 */
public class Main implements IXposedHookLoadPackage {
    private static final String TAG = "WearNoGms";
    private static final String GMS = "com.google.android.gms";
    /** microG's com.android.vending is a FakeStore stub: any market:// redirect to it is a dead end. */
    private static final String VENDING = "com.android.vending";
    private static final String WATCH_MANAGER = "com.samsung.android.app.watchmanager";
    private static final String CHINA_APP = "com.google.android.wearable.app.cn";

    @Override
    public void handleLoadPackage(LoadPackageParam lpp) {
        log("loaded in " + lpp.packageName + " (" + lpp.processName + ")");
        hideGms(lpp.classLoader);
        if (WATCH_MANAGER.equals(lpp.packageName)) {
            hookWatchManager(lpp.classLoader);
        } else if (lpp.packageName.startsWith("com.samsung.wearable.") || lpp.packageName.startsWith("com.samsung.android.waterplugin")) {
            hookWatchPlugin(lpp.classLoader);
        } else if (CHINA_APP.equals(lpp.packageName)) {
            hookChinaApp(lpp.classLoader);
        }
    }

    // ---- Wear OS China app: phone switching -----------------------------------------------

    /**
     * The China app ships the phone-switching ("node migration") code but keeps it behind a
     * Phenotype flag that is off, so WearableService.putConfig() rejects the SDK's migrating
     * ConnectionConfiguration with "called with a migrating config but the feature is not
     * enabled" (status 4014) and the plugin fails with PhoneSwitchingSetupStep API_ERROR.
     * Obfuscated names below are from Wear OS China 2.68.201.724051215.le:
     *  hzx.O() = PhoneSwitchingFeature.enablePhoneSwitching, hzx.N() = ...enableConnectionStateApi.
     */
    private static void hookChinaApp(ClassLoader cl) {
        for (String m : new String[] {"O", "N"}) {
            try {
                XposedHelpers.findAndHookMethod("hzx", cl, m, XC_MethodReplacement.returnConstant(true));
                log("hooked hzx." + m + "() -> true (phone switching feature flag)");
            } catch (Throwable t) {
                log("hzx." + m + " hook failed (China app version changed?): " + t);
            }
        }
        // hdd.t(fragmentTag, deviceAddress, callingPackage) builds the explicit Intent for
        // com.google.android.gms/...accountmatching.ui.AccountMatchingActivity; with microG the
        // start throws ActivityNotFoundException inside the transport thread and the migration
        // connection is torn down and retried forever. Point it at our invisible activity.
        try {
            XposedHelpers.findAndHookMethod("hdd", cl, "t", String.class, String.class, String.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Intent in = (Intent) param.getResult();
                            if (in == null) return;
                            in.setClassName("io.github.sype0.wearnogms", "io.github.sype0.wearnogms.NoopActivity");
                            log("AccountMatchingActivity intent redirected to NoopActivity, fragment=" + param.args[0]);
                        }
                    });
            log("hooked hdd.t (account matching UI intent)");
        } catch (Throwable t) {
            log("hdd.t hook failed (China app version changed?): " + t);
        }
    }

    // ---- Galaxy Watch plugin: phone-switching flow --------------------------------------

    private static final String CHINA_STEP =
            "com.google.android.libraries.wear.companion.setup.steps.china.ChinaPersistentServiceStep";
    private static final String CHINA_STEP_KT =
            "com.samsung.android.companionservice.oobe.steps.google.extension.ChinaPersistentServiceStepKt";

    /**
     * In phone-switching mode Samsung's GoogleResetSetupStepManager does not know the China SDK's
     * first step (ChinaPersistentServiceStep) and aborts with ERROR_RESET. The new-setup manager
     * (GoogleB2CSetupStepManager) runs ChinaPersistentServiceStepKt.work(step, lifecycleOwner); do the same.
     */
    private static void hookWatchPlugin(final ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.samsung.android.companionservice.oobe.SetupWizardSetupStepManager", cl,
                    "processUnknownSetupStep",
                    "com.google.android.libraries.wear.companion.setup.SetupStep",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            Object step = param.args[0];
                            String name = step == null ? "null" : step.getClass().getName();
                            log("processUnknownSetupStep: " + name);
                            if (step == null) return;
                            try {
                                // The SDK hands out an obfuscated subclass (e.g. wear_companion.Kz), so check by type.
                                Class<?> chinaStep = XposedHelpers.findClass(CHINA_STEP, cl);
                                if (!chinaStep.isInstance(step)) {
                                    log("not a ChinaPersistentServiceStep, leaving it to Samsung");
                                    return;
                                }
                                Object owner = XposedHelpers.callMethod(param.thisObject, "getLifeCycleOwner");
                                Class<?> kt = XposedHelpers.findClass(CHINA_STEP_KT, cl);
                                XposedHelpers.callStaticMethod(kt, "work", step, owner);
                                param.setResult(null);
                                log("handled ChinaPersistentServiceStep via " + CHINA_STEP_KT);
                            } catch (Throwable t) {
                                log("ChinaPersistentServiceStep handling failed: " + t);
                            }
                        }
                    });
            log("hooked SetupWizardSetupStepManager.processUnknownSetupStep");
        } catch (Throwable t) {
            log("plugin hook failed (not the setup process?): " + t);
        }
    }

    // ---- Galaxy Wearable specific -------------------------------------------------------

    private static void hookWatchManager(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.samsung.android.app.global.utils.GoogleRequirementUtils", cl,
                    "isChinaEdition", Context.class,
                    XC_MethodReplacement.returnConstant(true));
            log("hooked GoogleRequirementUtils.isChinaEdition -> true");
        } catch (Throwable t) {
            log("isChinaEdition hook failed: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod(
                    "com.samsung.android.app.twatchmanager.connectionmanager.util.BluetoothUuidUtil", cl,
                    "checkDeviceRegion", Context.class, BluetoothDevice.class,
                    XC_MethodReplacement.returnConstant(false));
            log("hooked BluetoothUuidUtil.checkDeviceRegion -> false");
        } catch (Throwable t) {
            log("checkDeviceRegion hook failed: " + t);
        }
    }

    // ---- Hide com.google.android.gms from PackageManager ---------------------------------

    private static void hideGms(ClassLoader cl) {
        final Class<?> apm;
        try {
            apm = XposedHelpers.findClass("android.app.ApplicationPackageManager", cl);
        } catch (Throwable t) {
            log("ApplicationPackageManager not found: " + t);
            return;
        }

        XC_MethodHook nameNotFound = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (isGms(param.args.length > 0 ? param.args[0] : null)) {
                    param.setThrowable(new PackageManager.NameNotFoundException(GMS));
                }
            }
        };
        for (String m : new String[]{
                "getPackageInfo", "getPackageInfoAsUser",
                "getApplicationInfo", "getApplicationInfoAsUser",
                "getPackageUid", "getPackageUidAsUser", "getPackageGids"}) {
            hookAll(apm, m, nameNotFound);
        }

        XC_MethodHook illegalArg = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (isGms(param.args.length > 0 ? param.args[0] : null)) {
                    param.setThrowable(new IllegalArgumentException("Unknown package: " + GMS));
                }
            }
        };
        for (String m : new String[]{"getApplicationEnabledSetting", "getInstallerPackageName"}) {
            hookAll(apm, m, illegalArg);
        }

        XC_MethodHook returnNull = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (isGms(param.args.length > 0 ? param.args[0] : null)) {
                    param.setResult(null);
                }
            }
        };
        for (String m : new String[]{"getLaunchIntentForPackage", "getLeanbackLaunchIntentForPackage",
                "getApplicationIcon", "getApplicationLabel"}) {
            hookAll(apm, m, returnNull);
        }

        XC_MethodHook filterList = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object result = param.getResult();
                if (!(result instanceof List)) return;
                List<?> list = (List<?>) result;
                try {
                    Iterator<?> it = list.iterator();
                    boolean removed = false;
                    while (it.hasNext()) {
                        if (isHidden(packageOf(it.next()))) {
                            it.remove();
                            removed = true;
                        }
                    }
                    if (removed) log("filtered hidden packages out of " + param.method.getName());
                } catch (UnsupportedOperationException e) {
                    // Immutable list: rebuild without GMS.
                    java.util.ArrayList<Object> copy = new java.util.ArrayList<>();
                    for (Object o : list) if (!isHidden(packageOf(o))) copy.add(o);
                    param.setResult(copy);
                }
            }
        };
        for (String m : new String[]{
                "getInstalledPackages", "getInstalledPackagesAsUser",
                "getInstalledApplications", "getInstalledApplicationsAsUser",
                "queryIntentServices", "queryIntentServicesAsUser",
                "queryIntentActivities", "queryIntentActivitiesAsUser",
                "queryBroadcastReceivers", "queryBroadcastReceiversAsUser",
                "queryContentProviders"}) {
            hookAll(apm, m, filterList);
        }

        XC_MethodHook nullIfGms = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (isHidden(packageOf(param.getResult()))) {
                    param.setResult(null);
                }
            }
        };
        for (String m : new String[]{"resolveService", "resolveServiceAsUser",
                "resolveActivity", "resolveActivityAsUser", "resolveContentProvider"}) {
            hookAll(apm, m, nullIfGms);
        }
        log("GMS and Play Store hidden from PackageManager");
    }

    private static void hookAll(Class<?> clazz, String method, XC_MethodHook hook) {
        try {
            if (XposedBridge.hookAllMethods(clazz, method, hook).isEmpty()) {
                log("no method named " + method);
            }
        } catch (Throwable t) {
            log("hook " + method + " failed: " + t);
        }
    }

    private static boolean isHidden(String pkg) {
        return GMS.equals(pkg) || VENDING.equals(pkg);
    }

    private static boolean isGms(Object arg) {
        if (arg instanceof String) return isHidden((String) arg);
        if (arg instanceof VersionedPackage) return isHidden(((VersionedPackage) arg).getPackageName());
        return false;
    }

    private static String packageOf(Object o) {
        if (o == null) return null;
        if (o instanceof PackageInfo) return ((PackageInfo) o).packageName;
        if (o instanceof ApplicationInfo) return ((ApplicationInfo) o).packageName;
        if (o instanceof ProviderInfo) return ((ProviderInfo) o).packageName;
        if (o instanceof ResolveInfo) {
            ResolveInfo ri = (ResolveInfo) o;
            if (ri.serviceInfo != null) return ri.serviceInfo.packageName;
            if (ri.activityInfo != null) return ri.activityInfo.packageName;
            if (ri.providerInfo != null) return ri.providerInfo.packageName;
        }
        return null;
    }

    private static void log(String msg) {
        XposedBridge.log(TAG + ": " + msg);
    }
}
