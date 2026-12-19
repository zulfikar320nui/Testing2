package com.local.fps15;

import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.view.Choreographer;

import java.lang.reflect.Field;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[FPSLimiter] ";
    private static final String MODULE_PKG = "com.local.fps15";
    private static final String PREF_NAME = "fps_config";
    private static final String KEY_GLOBAL_FPS = "global_fps";
    private static final String KEY_PKG_PREFIX = "pkg_fps_";

    private static final int DEFAULT_FPS = 15;
    private static final int MAX_FPS = 240;
    private static final long MIN_DELAY_NS = 1_000_000L; // 1 ms
    private static final long RELOAD_INTERVAL_MS = 1000L;

    private static final Object PREF_LOCK = new Object();

    // state[0] = jadwal frame berikutnya (ns), state[1] = FPS terakhir yang dipakai thread ini
    private static final ThreadLocal<long[]> FRAME_STATE = new ThreadLocal<long[]>() {
        @Override
        protected long[] initialValue() {
            return new long[]{0L, -1L};
        }
    };

    private static final ThreadLocal<Boolean> REENTRANT = new ThreadLocal<Boolean>() {
        @Override
        protected Boolean initialValue() {
            return Boolean.FALSE;
        }
    };

    private static volatile boolean hooked;
    private static volatile boolean fieldsResolved;
    private static volatile boolean loggedPrefError;
    private static volatile String activePackage;
    private static volatile XSharedPreferences prefs;
    private static volatile long lastCheckMs;
    private static volatile int currentTargetFps = DEFAULT_FPS;

    private static volatile Field cachedOuterField;
    private static volatile Field cachedHandlerField;
    private static volatile Field cachedTimestampField;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        if (hooked || lpparam == null || lpparam.packageName == null) {
            return;
        }

        // Hindari hook system_server dan proses modul sendiri
        if ("android".equals(lpparam.packageName)
                || MODULE_PKG.equals(lpparam.packageName)) {
            return;
        }

        activePackage = lpparam.packageName;
        int initialFps = refreshTargetFps(activePackage, true);

        Class<?> receiverClass;
        try {
            receiverClass = XposedHelpers.findClass(
                    "android.view.Choreographer$FrameDisplayEventReceiver",
                    lpparam.classLoader
            );
        } catch (Throwable t) {
            XposedBridge.log(TAG + "FrameDisplayEventReceiver tidak ditemukan di " + activePackage);
            return;
        }

        resolveFields(receiverClass);

        try {
            XposedHelpers.findAndHookMethod(
                    receiverClass,
                    "run",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (Boolean.TRUE.equals(REENTRANT.get())) {
                                return;
                            }
                            Object receiver = param.thisObject;
                            if (!(receiver instanceof Runnable)) {
                                return;
                            }

                            int targetFps = refreshTargetFps(activePackage, false);
                            long[] state = FRAME_STATE.get();

                            // 0 = limit nonaktif (FPS native)
                            if (targetFps <= 0) {
                                state[0] = 0L;
                                state[1] = 0L;
                                return;
                            }

                            // Jika user ganti FPS saat app berjalan, reset jadwal langsung
                            if (state[1] != targetFps) {
                                state[0] = 0L;
                                state[1] = targetFps;
                            }

                            long intervalNs = 1_000_000_000L / targetFps;
                            long nowNs = System.nanoTime();
                            long targetNs = state[0];

                            if (targetNs == 0L || nowNs >= targetNs) {
                                advanceSchedule(state, nowNs, targetNs, intervalNs);
                                updateTimestampIfPossible(receiver, nowNs);
                                return;
                            }

                            long remainingNs = targetNs - nowNs;
                            if (remainingNs <= MIN_DELAY_NS) {
                                advanceSchedule(state, nowNs, targetNs, intervalNs);
                                updateTimestampIfPossible(receiver, nowNs);
                                return;
                            }

                            Handler handler = getChoreographerHandler(receiver);
                            if (handler == null) {
                                return;
                            }

                            long delayMs = (remainingNs + 999_999L) / 1_000_000L;
                            long sendAtUptimeMs = SystemClock.uptimeMillis() + Math.max(1L, delayMs);

                            REENTRANT.set(Boolean.TRUE);
                            try {
                                Runnable r = (Runnable) receiver;
                                handler.removeCallbacks(r);
                                Message msg = Message.obtain(handler, r);
                                msg.setAsynchronous(true);
                                if (handler.sendMessageAtTime(msg, sendAtUptimeMs)) {
                                    param.setResult(null);
                                }
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + "Gagal reschedule: " + t);
                            } finally {
                                REENTRANT.set(Boolean.FALSE);
                            }
                        }
                    }
            );
            hooked = true;
            XposedBridge.log(TAG + "Hook aktif di " + activePackage
                    + " (awal: " + formatFps(initialFps) + ")");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Error hook di " + activePackage + ": " + t);
        }
    }

    private static int refreshTargetFps(String packageName, boolean force) {
        if (packageName == null) {
            return currentTargetFps;
        }
        long nowMs = SystemClock.elapsedRealtime();
        if (!force && lastCheckMs != 0L && (nowMs - lastCheckMs) < RELOAD_INTERVAL_MS) {
            return currentTargetFps;
        }
        synchronized (PREF_LOCK) {
            nowMs = SystemClock.elapsedRealtime();
            if (!force && lastCheckMs != 0L && (nowMs - lastCheckMs) < RELOAD_INTERVAL_MS) {
                return currentTargetFps;
            }
            lastCheckMs = nowMs;
            try {
                if (prefs == null) {
                    prefs = new XSharedPreferences(MODULE_PKG, PREF_NAME);
                }
                if (force || prefs.hasFileChanged()) {
                    prefs.reload();
                }

                String pkgKey = KEY_PKG_PREFIX + packageName;
                int resolved;
                if (prefs.contains(pkgKey)) {
                    resolved = prefs.getInt(pkgKey, 0);
                } else {
                    resolved = prefs.getInt(KEY_GLOBAL_FPS, DEFAULT_FPS);
                }

                resolved = clampFps(resolved);
                if (!force && resolved != currentTargetFps) {
                    XposedBridge.log(TAG + packageName + " berubah ke " + formatFps(resolved));
                }
                currentTargetFps = resolved;
                loggedPrefError = false;
            } catch (Throwable t) {
                if (!loggedPrefError) {
                    loggedPrefError = true;
                    XposedBridge.log(TAG + "Gagal baca prefs: " + t);
                }
            }
            return currentTargetFps;
        }
    }

    private static int clampFps(int value) {
        if (value <= 0) {
            return 0;
        }
        return Math.min(value, MAX_FPS);
    }

    private static String formatFps(int fps) {
        return fps <= 0 ? "OFF (native)" : fps + " FPS";
    }

    private static void advanceSchedule(long[] state, long nowNs, long targetNs, long intervalNs) {
        long next = (targetNs == 0L)
                ? (nowNs + intervalNs)
                : (targetNs + intervalNs);
        // Cegah burst catch-up setelah app idle / dari background
        state[0] = (next <= nowNs) ? (nowNs + intervalNs) : next;
    }

    private static void resolveFields(Class<?> receiverClass) {
        if (fieldsResolved) {
            return;
        }
        synchronized (MainHook.class) {
            if (fieldsResolved) {
                return;
            }
            Field outer = findFieldSafe(receiverClass, "this$0");
            if (outer == null) {
                for (Field f : receiverClass.getDeclaredFields()) {
                    if (f.getType() == Choreographer.class) {
                        f.setAccessible(true);
                        outer = f;
                        break;
                    }
                }
            }
            cachedOuterField = outer;

            Field handler = findFieldSafe(Choreographer.class, "mHandler");
            if (handler == null) {
                for (Field f : Choreographer.class.getDeclaredFields()) {
                    if (Handler.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        handler = f;
                        break;
                    }
                }
            }
            cachedHandlerField = handler;

            Field tsField = findFieldSafe(receiverClass, "mTimestampNanos");
            if (tsField != null && tsField.getType() == long.class) {
                cachedTimestampField = tsField;
            }
            fieldsResolved = true;
        }
    }

    private static Field findFieldSafe(Class<?> clazz, String name) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                Field f = current.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static Handler getChoreographerHandler(Object receiver) {
        try {
            if (cachedOuterField == null || cachedHandlerField == null) {
                return null;
            }
            Object choreographer = cachedOuterField.get(receiver);
            if (choreographer == null) {
                return null;
            }
            Object h = cachedHandlerField.get(choreographer);
            return (h instanceof Handler) ? (Handler) h : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void updateTimestampIfPossible(Object receiver, long nowNs) {
        try {
            if (cachedTimestampField != null) {
                cachedTimestampField.setLong(receiver, nowNs);
            }
        } catch (Throwable ignored) {
        }
    }
}
