package io.github.juanluci.starling;

// Experimental bridge: Biomeria's profile-aware StarlingActivity plus ShulkDS v1.0.9
// dual-display/lid/IME integration (upstream commit 969b090d034316365c84a70ce03a7405dc71ba4c).
// See assets/shulkds/LICENSE and THIRD_PARTY_NOTICES.md.


import com.biomeria.launcher.R;

import android.Manifest;
import android.app.AlertDialog;
import android.app.NativeActivity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.CombinedVibration;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.text.format.DateFormat;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Display;
import android.view.Window;
import android.view.InputDevice;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.system.ErrnoException;
import android.system.Os;
import java.io.File;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.security.Key;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The game runs in libhorizon_android (NativeActivity); this only does what the NDK cannot:
 * tells the game where its folder is (Starling in shared storage once the player allows it), hides the
 * system bars, keeps the screen on while the game is in front, tells the game how tall the
 * on-screen keyboard is (it no longer shrinks the window since edge-to-edge) and where the
 * camera cutout reaches into the window, and ends the process with the activity, since the
 * game's event loop cannot start twice in one process.
 * The game calls the public methods from its own thread (android_lib.rs): the file manager, the
 * file picker, the clipboard, the keyboard's editor (TextMirror), the browser, the keystore, the
 * mouse's capture and the controllers' makers and motors.
 */
public class StarlingActivity extends NativeActivity {
    private DisplayPreferences displayPreferences;
    private static final int PICK_FILE = 1;
    /** Horizon Android's folder picked: its worlds and packs come over (HorizonImport). */
    private static final int PICK_HORIZON = 2;
    /** Android's answer to the permissions the running build's mods need. */
    private static final int MOD_PERMISSIONS = 3;

    /** The build with native mods this game runs (loadGame), or null for the APK's own. */
    private File modBuild;

    /** The build with native mods loaded in place of the APK's library (android_lib.rs). */
    private static final String GAME_LIBRARY = "STARLING_GAME_LIBRARY";
    /** This install of the APK (NativeMods.stamp), for game/native_builds.rs. */
    private static final String APK_STAMP = "STARLING_APK";

    /**
     * Loads the game library with this class loader, so the native methods resolve: a build with
     * native mods when one is chosen (NativeMods), else the APK's own. NativeActivity then loads
     * the APK's library, whose entry point (starling_on_create, android_lib.rs) hands over to the
     * build named by GAME_LIBRARY, the very library loaded here.
     */
    private void loadGame() {
        // The game's thread (android_main, which android-activity starts with std's default 2 MiB
        // stack) builds the game and the world renderer in frames of about a megabyte each since
        // Horizon of 2026-11, past that stack's end. Rust's threads take this size unless they ask
        // for one, and std reads it once, at the first thread: before the library is loaded. As
        // Linux gives a desktop game's main thread; the player's own setting is kept.
        try {
            Os.setenv("RUST_MIN_STACK",
                    android.os.Process.is64Bit() ? "16777216" : "8388608", false);
        } catch (ErrnoException e) {
            // std's default then.
        }
        String stamp = NativeMods.stamp(this);
        if (stamp != null) {
            try {
                // The game writes it beside the builds it downloads, and tells an old build by it.
                Os.setenv(APK_STAMP, stamp, true);
            } catch (ErrnoException e) {
                // The game then marks no build as made for this install: none loads.
            }
        }
        // Native builds are not enabled until the ShulkDS mod ABI has been validated.
        try {
            Os.unsetenv(GAME_LIBRARY);
        } catch (ErrnoException error) {
            throw new IllegalStateException("Cannot isolate the experimental native library", error);
        }
        System.loadLibrary("horizon_android");
    }

    /** The keyboard's height in window pixels, 0 when it is hidden (android_lib.rs). */
    private static native void onImeHeight(int pixels);

    /** How far the camera cutout reaches into the window from each edge, in window pixels;
     *  all 0 without one, and before Android 9 (android_lib.rs). */

    /** Android took back the pointer the game had captured (android_lib.rs). */
    private static native void onPointerCaptureLost();


    /** The game holds the pointer (capturePointer); on the UI thread only. */
    private boolean pointerWanted;

    private ClipboardManager clipboard;
    private SecondaryDisplay secondaryDisplay;
    private SensorManager sensorManager;
    private Sensor hingeSensor;
    private boolean hingeRegistered;
    private boolean hingeSeenOpen;
    private boolean hingeClosed;
    private boolean screenOff;
    private volatile boolean lidSleepEnabled = true;
    private View lidSleepScrim;
    private BroadcastReceiver screenPowerReceiver;

    private final SensorEventListener hingeListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event.values == null || event.values.length == 0) {
                return;
            }
            float deg = event.values[0];
            if (Float.isNaN(deg) || Float.isInfinite(deg) || deg < 0f) {
                return;
            }
            boolean prevClosed = hingeClosed;
            if (deg >= 30f) {
                hingeSeenOpen = true;
            }
            if (hingeSeenOpen) {
                if (deg <= 15f) {
                    hingeClosed = true;
                } else if (deg >= 28f) {
                    hingeClosed = false;
                }
            }
            onClamshellHingeAngle(deg);
            if (hingeClosed != prevClosed) {
                applyLidSleepWindowState();
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };


    private static native void onStorage(String folder);
    private static native void onClamshellHingeAngle(float degrees);
    private static native void onScreenPowerChanged(boolean interactive);


    /** The game has drawn: the window may show (firstFrame). */
    private volatile boolean drawn;
    private String slot;
    private File profileFiles;
    private boolean restarting;

    /** NativeActivity uses this path for ANativeActivity.internalDataPath. */
    @Override public File getFilesDir() {
        return profileFiles == null ? super.getFilesDir() : profileFiles;
    }

    public void openDiagnostics() {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                startActivity(new Intent(StarlingActivity.this, DiagnosticsActivity.class)
                        .putExtra(BiomeriaProfiles.EXTRA_SLOT, slot));
            }
        });
    }

    /** Only the explicitly exported diagnostic ZIP is shared; no app data directory grant. */
    public void shareDiagnostic(final String name) {
        if (!name.matches("starling-diagnostics-[0-9]+\\.zip")) return;
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Uri uri = UpdateProvider.reportUri(getPackageName(), slot, name);
                Intent send = new Intent(Intent.ACTION_SEND).setType("application/zip");
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.setClipData(ClipData.newRawUri("diagnostic report", uri));
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(Intent.createChooser(send, null)); }
                catch (ActivityNotFoundException e) { android.util.Log.w("starling", "No report sharing activity", e); }
            }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        slot = BiomeriaProfiles.slot(getIntent().getStringExtra(BiomeriaProfiles.EXTRA_SLOT));
        try {
            profileFiles = BiomeriaProfiles.existing(super.getFilesDir(), slot);
        } catch (java.io.FileNotFoundException error) {
            throw new IllegalStateException("Rust profile was not prepared by its launcher", error);
        }
        StartupRecovery.begin(this);
        loadGame();
        // Never request ShulkDS shared storage: ANativeActivity uses the isolated profile.
        onStorage(null);
        super.onCreate(savedInstanceState);
        secondaryDisplay = new SecondaryDisplay(this);
        displayPreferences = new DisplayPreferences(this);
        // Made here, on the UI thread: the game reads and writes it from its own.
        clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        // As games do: watching, a controller or a benchmark can go minutes without a touch.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // A NativeActivity's window counts as drawn at once, so the system's starting window (the
        // app icon) went and the screen behind showed until the game's first frame: the window
        // is held back until the game says it has drawn, or ten seconds at most.
        final View decor = getWindow().getDecorView();
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (!drawn) {
                    return false;
                }
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                return true;
            }
        });
        decor.postDelayed(new Runnable() {
            @Override
            public void run() {
                showFirstFrame();
            }
        }, 10000);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attributes);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getDecorView().setOnApplyWindowInsetsListener(
                    new View.OnApplyWindowInsetsListener() {
                        @Override
                        public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                            view.post(() -> displayPreferences.layout());
                            if (Build.VERSION.SDK_INT >= 30) {
                                onImeHeight(insets.getInsets(WindowInsets.Type.ime()).bottom);
                                // The keyboard brings the navigation bar back, and it stayed
                                // after the keyboard went: home sat beside the chat's keys.
                                if (insets.isVisible(WindowInsets.Type.navigationBars())
                                        || insets.isVisible(WindowInsets.Type.statusBars())) {
                                    view.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            hideSystemBars();
                                        }
                                    });
                                }
                            }
                            return view.onApplyWindowInsets(insets);
                        }
                    });
        }
        hideSystemBars();

        lidSleepScrim = new View(this);
        lidSleepScrim.setBackgroundColor(Color.BLACK);
        lidSleepScrim.setClickable(false);
        lidSleepScrim.setFocusable(false);
        lidSleepScrim.setFocusableInTouchMode(false);
        lidSleepScrim.setVisibility(View.GONE);
        addContentView(lidSleepScrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (Build.VERSION.SDK_INT >= 30 && sensorManager != null) {
            hingeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE);
        }

        screenPowerReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) {
                    return;
                }
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    screenOff = true;
                    onScreenPowerChanged(false);
                    applyLidSleepWindowState();
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    screenOff = false;
                    onScreenPowerChanged(true);
                    applyLidSleepWindowState();
                }
            }
        };
        IntentFilter powerFilter = new IntentFilter();
        powerFilter.addAction(Intent.ACTION_SCREEN_OFF);
        powerFilter.addAction(Intent.ACTION_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenPowerReceiver, powerFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenPowerReceiver, powerFilter);
        }
    }


    public void setLidSleepEnabled(final boolean enabled) {
        lidSleepEnabled = enabled;
        applyLidSleepWindowState();
    }

    private void applyLidSleepWindowState() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                boolean sleeping = lidSleepEnabled && (hingeClosed || screenOff);
                Window win = getWindow();
                if (win != null) {
                    if (sleeping) {
                        win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } else {
                        win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    }
                }
                if (lidSleepScrim != null) {
                    lidSleepScrim.setVisibility(
                            (lidSleepEnabled && hingeClosed) ? View.VISIBLE : View.GONE);
                }
                if (secondaryDisplay != null) {
                    secondaryDisplay.setSleeping(sleeping);
                }
                if (!sleeping) {
                    hideSystemBars();
                }
            }
        });
    }


    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String requested = BiomeriaProfiles.slot(intent.getStringExtra(BiomeriaProfiles.EXTRA_SLOT));
        if (!slot.equals(requested)) restartInto(requested, "Abriendo otra instancia de Rust…");
    }

    /**
     * Tells the game where the camera cutout reaches into the window (in landscape, along the
     * short edge it sits on), so the touch controls and the chat keep clear of it (#166).
     */
    void reportCutout(int left, int top, int right, int bottom) {
        // ShulkDS v1.0.9 does not export Starling's later onSafeInsets callback.
    }

    public void setDisplayPreferences(int cutout, int orientations, int rotation, int width, int height) {
        runOnUiThread(() -> displayPreferences.set(cutout, orientations, rotation, width, height));
    }

    @Override
    protected void onResume() {
        super.onResume();
        displayPreferences.listen(true);
        displayPreferences.layout();
        // Reconcile actual power state on resume, including screen-off missed while inactive.
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        screenOff = power != null && !power.isInteractive();
        onScreenPowerChanged(!screenOff);
        applyLidSleepWindowState();
        if (hingeSensor != null && sensorManager != null && !hingeRegistered) {
            hingeRegistered = sensorManager.registerListener(
                    hingeListener, hingeSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
        if (secondaryDisplay != null) secondaryDisplay.resume();
    }

    @Override
    protected void onPause() {
        if (hingeRegistered && sensorManager != null) {
            sensorManager.unregisterListener(hingeListener);
            hingeRegistered = false;
        }
        if (secondaryDisplay != null) secondaryDisplay.pause();
        displayPreferences.listen(false);
        super.onPause();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        getWindow().getDecorView().post(() -> displayPreferences.layout());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    /**
     * Capture the mouse for the game's mouse look, or let it go (the game's MouseHandler.grabMouse
     * and releaseMouse): captured, its pointer hides and its moves come to the game as relative
     * motion, through NativeActivity's input queue like every other event.
     */
    public void capturePointer(final boolean capture) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                pointerWanted = capture;
                View decor = getWindow().getDecorView();
                if (capture) {
                    decor.requestPointerCapture();
                } else {
                    decor.releasePointerCapture();
                }
            }
        });
    }

    @Override
    public void onPointerCaptureChanged(boolean hasCapture) {
        super.onPointerCaptureChanged(hasCapture);
        // Lost while the game holds it (the window's focus went): the game lets go too.
        if (!hasCapture && pointerWanted) {
            pointerWanted = false;
            onPointerCaptureLost();
        }
    }

    /** A controller's maker (its USB vendor id), for the game's button pictures; 0 unknown. */
    public int padVendor(int deviceId) {
        InputDevice device = InputDevice.getDevice(deviceId);
        return device == null ? 0 : device.getVendorId();
    }

    /** A controller's name, for the game's log; null once it is gone. */
    public String padName(int deviceId) {
        InputDevice device = InputDevice.getDevice(deviceId);
        return device == null ? null : device.getName();
    }

    /**
     * Vibrate a controller for `millis` ms, its heavy motor at `strong` and its light one at
     * `weak` (0 to 255, 0 still): each of its motors from Android 12, before that its one
     * vibrator at the stronger. A pad without motors stays still.
     */
    @SuppressWarnings("deprecation")
    public void vibratePad(int deviceId, int millis, int strong, int weak) {
        InputDevice device = InputDevice.getDevice(deviceId);
        if (device == null || millis <= 0) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager motors = device.getVibratorManager();
            int[] ids = motors.getVibratorIds();
            CombinedVibration.ParallelCombination all = CombinedVibration.startParallel();
            boolean any = false;
            for (int i = 0; i < ids.length; i++) {
                // A pad's first motor is its heavy one (the evdev rumble's strong magnitude).
                int level = Math.min(i == 0 ? strong : weak, 255);
                if (level > 0) {
                    all.addVibrator(ids[i], VibrationEffect.createOneShot(millis, level));
                    any = true;
                }
            }
            if (any) {
                motors.vibrate(all.combine());
            }
            return;
        }
        Vibrator motor = device.getVibrator();
        int level = Math.min(Math.max(strong, weak), 255);
        if (motor.hasVibrator() && level > 0) {
            motor.vibrate(VibrationEffect.createOneShot(millis, level));
        }
    }

    /** The sensors, for the gyroscope the touch controls can aim with. */
    private SensorManager sensors;
    /** What the gyroscope turned since the game last took it: radians about the device's own x
     *  and y (those of its natural portrait). */
    private final float[] gyroTurned = new float[2];
    /** The last gyroscope event's time (ns), 0 before the first one since it started. */
    private long gyroLast;
    private final SensorEventListener gyroListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            long last = gyroLast;
            gyroLast = event.timestamp;
            float seconds = (event.timestamp - last) * 1e-9f;
            // The first event, or one after a gap: nothing to integrate over.
            if (last == 0 || seconds <= 0 || seconds > 0.1f) {
                return;
            }
            synchronized (gyroTurned) {
                gyroTurned[0] += event.values[0] * seconds;
                gyroTurned[1] += event.values[1] * seconds;
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };

    /** Start or stop listening to the gyroscope; false when the phone has none. */
    public boolean gyroscope(boolean on) {
        if (sensors == null) {
            sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        }
        Sensor gyro = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (gyro == null) {
            return false;
        }
        if (on) {
            gyroLast = 0;
            // Every 5 ms (200 Hz, the most an app gets without asking for more): a frame at
            // 120 fps still has a turn to take.
            sensors.registerListener(gyroListener, gyro, 5000);
        } else {
            sensors.unregisterListener(gyroListener);
        }
        synchronized (gyroTurned) {
            gyroTurned[0] = 0;
            gyroTurned[1] = 0;
        }
        return true;
    }

    /** What the gyroscope turned since the last call (radians about the device's x and y) and
     *  the display's rotation (Surface.ROTATION_*); it counts again from there. */
    @SuppressWarnings("deprecation")
    public float[] takeGyro() {
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        synchronized (gyroTurned) {
            float[] taken = {gyroTurned[0], gyroTurned[1], rotation};
            gyroTurned[0] = 0;
            gyroTurned[1] = 0;
            return taken;
        }
    }

    /**
     * Buzz the phone itself for `millis` ms at its default strength: the touch controls'
     * feedback (a block broken, a stack split), as Bedrock's. A phone without a motor stays still;
     * 0 stops a buzz under way (vibration just turned off).
     */
    @SuppressWarnings("deprecation")
    public void vibrate(int millis) {
        Vibrator motor;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager motors =
                (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            motor = motors == null ? null : motors.getDefaultVibrator();
        } else {
            motor = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (motor == null || !motor.hasVibrator()) {
            return;
        }
        if (millis <= 0) {
            motor.cancel();
        } else {
            motor.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_FILE && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            // The game shows the copy arriving in its inbox, then the import.
            LauncherActivity.receive(this, data.getData(), null);
        } else if (requestCode == PICK_HORIZON && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            HorizonImport.start(this, data.getData());
        }
    }

    @Override
    protected void onDestroy() {
        if (hingeRegistered && sensorManager != null) {
            sensorManager.unregisterListener(hingeListener);
            hingeRegistered = false;
        }
        if (screenPowerReceiver != null) {
            unregisterReceiver(screenPowerReceiver);
            screenPowerReceiver = null;
        }
        if (secondaryDisplay != null) secondaryDisplay.destroy();
        // The world was saved when the game left the screen (game/saving.rs, save_for_background).
        android.os.Process.killProcess(android.os.Process.myPid());
        super.onDestroy();
    }

    /** Put the on-screen keyboard away, however it was shown. */
    public void hideKeyboard() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (secondaryDisplay != null) {
                    secondaryDisplay.hideKeyboard();
                }
                if (mirror != null) {
                    mirror.hide();
                }
                InputMethodManager keyboard =
                        (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                android.os.IBinder token = getWindow().getDecorView().getWindowToken();
                if (keyboard != null && token != null) {
                    keyboard.hideSoftInputFromWindow(token, 0);
                }
            }
        });
    }

    /** The editor behind the keyboard (TextMirror), made the first time the game asks for it. */
    private TextMirror mirror;

    /**
     * The game's text field in the keyboard's editor, which takes the focus and shows the keyboard
     * (game/touch/text_mirror.rs; TextMirror.update says what the numbers are).
     */
    public void showTextMirror(final String text, final int cursor, final int anchor,
            final int maxLength, final int flags, final int generation) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (secondaryDisplay != null) {
                    secondaryDisplay.hideKeyboard();
                }
                android.view.View decor = getWindow().getDecorView();
                decor.setFocusable(false);
                decor.setFocusableInTouchMode(false);
                if (decor instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) decor).setDescendantFocusability(
                            android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
                }
                if (mirror == null) {
                    mirror = new TextMirror(StarlingActivity.this);
                    mirror.setDismissListener(new Runnable() {
                        @Override
                        public void run() {
                            mirror.hide();
                            TextMirror.onMirrorDismissed();
                        }
                    });
                    addContentView(mirror, new android.view.ViewGroup.LayoutParams(1, 1));
                }
                mirror.show(text, cursor, anchor, maxLength, flags, generation);
            }
        });
    }

    /** The game changed its field itself (Tab, the history, a line sent): the editor follows. */
    public void updateTextMirror(final String text, final int cursor, final int anchor,
            final int maxLength, final int flags, final int generation) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mirror != null) {
                    mirror.update(text, cursor, anchor, maxLength, flags, generation);
                }
            }
        });
    }

    /** The keyboard and its editor put away. */
    public void hideTextMirror() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (secondaryDisplay != null) {
                    secondaryDisplay.hideTextMirror();
                }
                if (mirror != null) {
                    mirror.hide();
                }
                android.view.View game = getWindow().getDecorView();
                InputMethodManager keyboard =
                        (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                android.os.IBinder token = game.getWindowToken();
                if (keyboard != null && token != null) {
                    keyboard.hideSoftInputFromWindow(token, 0);
                }
            }
        });
    }

    /** The game drew its first frame: let the window show. */
    public void firstFrame() {
        StartupRecovery.shown(this);
        showFirstFrame();
    }

    private void showFirstFrame() {
        NativeMods.started(this);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                drawn = true;
                getWindow().getDecorView().invalidate();
                askModPermissions();
            }
        });
    }

    /** Android's permission for each of build.json's (native_mod_permissions.py), and its words. */
    private static final String[][] MOD_PERMISSION_NAMES = {
        {"microphone", Manifest.permission.RECORD_AUDIO, "the microphone"},
    };

    /** Asked once a run, on the first frame (firstFrame may come twice). */
    private boolean modPermissionsAsked;

    /**
     * The permissions the running build's mods need and do not hold (NativeMods.permissions),
     * asked once the game shows, saying which mod wants what: Continue hands them to Android's own
     * question; Not now leaves them, and this build does not ask again. The mods themselves are as
     * their makers wrote them: a mod that opens the microphone without the permission only gets
     * silence.
     */
    private void askModPermissions() {
        if (modPermissionsAsked || modBuild == null || NativeMods.permissionsDeclined(modBuild)) {
            return;
        }
        modPermissionsAsked = true;
        Map<String, List<String>> wanted = NativeMods.permissions(modBuild);
        final List<String> missing = new ArrayList<>();
        StringBuilder said = new StringBuilder();
        for (String[] known : MOD_PERMISSION_NAMES) {
            List<String> mods = wanted.get(known[0]);
            if (mods == null || checkSelfPermission(known[1]) == PackageManager.PERMISSION_GRANTED) {
                continue;
            }
            missing.add(known[1]);
            if (said.length() > 0) {
                said.append('\n');
            }
            said.append(modNames(mods)).append(mods.size() == 1 ? " wants " : " want ")
                    .append(known[2]).append('.');
        }
        if (missing.isEmpty()) {
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("A native mod needs a permission")
                .setMessage(said + "\n\nAndroid asks you next. You can change it later in the "
                        + "app's settings.")
                .setPositiveButton("Continue", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        requestPermissions(missing.toArray(new String[0]), MOD_PERMISSIONS);
                    }
                })
                .setNegativeButton("Not now", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        NativeMods.declinePermissions(modBuild);
                    }
                })
                .show();
    }

    /**
     * The player's own build server for native mods (game/native_builds.rs): only ever typed here,
     * so no link or file can choose it. The game it sends back runs inside this app, so the warning
     * says that plainly.
     */
    public void askBuildServer(final String current) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                showBuildServerDialog(current);
            }
        });
    }

    private void showBuildServerDialog(String current) {
        final EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("https://example.com");
        address.setText(current);
        float dp = getResources().getDisplayMetrics().density;
        // The game's own look, not the system's white box; the keyboard leaves the warning in view.
        GradientDrawable box = new GradientDrawable();
        box.setColor(0xFF1E2127);
        box.setCornerRadius(8 * dp);
        box.setStroke(Math.round(dp), 0xFF8B7CF6);
        address.setBackground(box);
        address.setTextColor(0xFFFFFFFF);
        address.setHintTextColor(0xFF8A8F98);
        address.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp),
                Math.round(10 * dp));
        address.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        FrameLayout frame = new FrameLayout(this);
        int side = Math.round(20 * dp);
        frame.setPadding(side, 0, side, 0);
        frame.addView(address);

        String warning = "WE TAKE NO RESPONSIBILITY FOR OTHER BUILD SERVERS";
        SpannableStringBuilder message = new SpannableStringBuilder(warning);
        message.setSpan(new ForegroundColorSpan(0xFFFF5252), 0, warning.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        message.setSpan(new RelativeSizeSpan(1.3f), 0, warning.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        message.setSpan(new StyleSpan(Typeface.BOLD), 0, warning.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        message.append("\n\nThe game another server sends back runs inside Starling with full "
                + "access, including your worlds and your signed-in account. Only use a server you "
                + "run yourself or fully trust. Your native mods are the only files sent to it.");

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Build server")
                .setMessage(message)
                .setView(frame)
                .setPositiveButton("Use this server", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String typed = address.getText().toString();
                        if (NativeMods.isBuildServer(typed)) {
                            NativeMods.chooseBuildServer(StarlingActivity.this, typed);
                        } else {
                            Toast.makeText(StarlingActivity.this,
                                    "That is not an https:// address. Nothing changed.",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNeutralButton("Use Starling's", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        NativeMods.chooseBuildServer(StarlingActivity.this, null);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Mod ids as the player reads them: "voicechat" is Voicechat, two are "A and B". */
    private static String modNames(List<String> ids) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (i > 0) {
                names.append(i == ids.size() - 1 ? " and " : ", ");
            }
            names.append(id.isEmpty() ? id : Character.toUpperCase(id.charAt(0)) + id.substring(1));
        }
        return names.toString();
    }

    public boolean fileAccessAllowed() {
        return true;
    }

    public void openFileAccessSettings() {
        runOnUiThread(() -> openFolder(getFilesDir().getPath()));
    }

    /**
     * Start the game again in a new process (the game folder is chosen at start): LauncherActivity,
     * in a process of its own, waits for this one to end.
     */
    public void restart() {
        restart(null);
    }

    /**
     * As {@link #restart()}, with what the restart screen says meanwhile (the reason, in the
     * player's language: the world's mods, the launcher, the files moving); null for the default.
     */
    public void restart(String message) {
        restartInto(slot, message);
    }

    private void restartInto(String requested, String message) {
        runOnUiThread(() -> {
            if (restarting || isFinishing()) return;
            restarting = true;
            Intent again = new Intent(this, LauncherActivity.class)
                    .putExtra(BiomeriaProfiles.EXTRA_SLOT, requested)
                    .putExtra(LauncherActivity.AFTER, android.os.Process.myPid())
                    .putExtra(LauncherActivity.MESSAGE, message)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(again);
            finish();
            overridePendingTransition(0, 0);
        });
    }

    /** The system's file picker; the file chosen goes to the game's import inbox. */
    public boolean pickFile() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try {
                    startActivityForResult(intent, PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    // No picker: nothing to show.
                }
            }
        });
        return true;
    }

    /** Whether Horizon Android is on the phone, so its worlds can come over (the setup asks). */
    public boolean horizonAndroidInstalled() {
        return HorizonImport.installed(this);
    }

    /**
     * The system's folder picker on Horizon Android's folder; its worlds and packs go to the
     * game's import inbox (HorizonImport). False when it is not installed or nothing can pick.
     */
    public boolean importFromHorizonAndroid() {
        if (!HorizonImport.installed(this)) {
            return false;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    startActivityForResult(HorizonImport.picker(), PICK_HORIZON);
                } catch (ActivityNotFoundException e) {
                    // No folder picker: nothing to show.
                }
            }
        });
        return true;
    }

    /**
     * The system's file manager on a folder; false where none can show it. A folder of the game's
     * opens through this app's own provider (GameFolderProvider), which shows it in shared storage
     * and in the app's own files alike, as Horizon Android did. Another one of shared storage opens
     * through the storage's provider. When nothing opens, the player is told where to look.
     */
    public boolean openFolder(String path) {
        File target = new File(path);
        String id = new GameFolder(getFilesDir(), BiomeriaProfiles.documentRoot(slot)).idOf(target);
        if (id != null
                && viewFolder(DocumentsContract.buildDocumentUri(getPackageName() + ".documents", id))) {
            return true;
        }
        String root = Environment.getExternalStorageDirectory().getPath();
        boolean shared = path.startsWith(root + "/");
        if (shared) {
            String relative = path.substring(root.length() + 1);
            Uri folder = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents", "primary:" + relative);
            if (viewFolder(folder)) {
                return true;
            }
        }
        // A folder the Files app can't show at all (the app's own native mods) is the game's to
        // explain: it offers the Starling folder.
        if (id != null || shared) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(StarlingActivity.this, R.string.open_folder_failed,
                            Toast.LENGTH_LONG).show();
                }
            });
        }
        return false;
    }

    /**
     * A folder document in the system's Files app, which shows any provider's, else in any file
     * manager that takes one. Some phones' own file managers take the intent and show nothing for
     * another app's documents, so the system's goes first.
     */
    private boolean viewFolder(Uri folder) {
        String[] packages = {"com.google.android.documentsui", "com.android.documentsui", null};
        for (String app : packages) {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (app != null) {
                intent.setPackage(app);
            }
            try {
                startActivity(intent);
                return true;
            } catch (ActivityNotFoundException | SecurityException e) {
                android.util.Log.i("starling", "No folder view in " + app + ": " + e);
            }
        }
        return false;
    }

    /**
     * Keeps the process in the foreground (WorkService) while the game waits for `reason`
     * (the sign-in in the browser, a download), with `line` in its notification; `on` false lets
     * that reason go.
     */
    public void keepWorking(String reason, String line, boolean on) {
        WorkService.hold(this, reason, line, on);
    }

    /** The system's browser on an https:// page (the Microsoft sign-in); false where none can. */
    public boolean openLink(String url) {
        if (!url.startsWith("https://")) {
            return false;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    /** The active network's DNS servers, for the SRV records that name most big servers
     * (Android has no resolv.conf to read them from); empty when there is no network. */
    public String[] dnsServers() {
        ConnectivityManager connectivity =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network network = connectivity == null ? null : connectivity.getActiveNetwork();
        LinkProperties link = network == null ? null : connectivity.getLinkProperties(network);
        if (link == null) {
            return new String[0];
        }
        List<InetAddress> servers = link.getDnsServers();
        String[] out = new String[servers.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = servers.get(i).getHostAddress();
        }
        return out;
    }

    /** The clipboard's text, or null when it holds none. */
    public String clipboardText() {
        ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            return null;
        }
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        return text == null ? null : text.toString();
    }

    public boolean setClipboardText(String text) {
        if (clipboard == null) {
            return false;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("Starling", text));
        return true;
    }

    /** The display's fastest refresh rate (Hz), which a game without a frame cap asks for: left
     * to itself, a phone's own policy may hold a game at 60 Hz on a 120 or 144 Hz screen. 0 where
     * Android does not say. */
    @SuppressWarnings("deprecation")
    public float maxRefreshRate() {
        android.view.Display display = Build.VERSION.SDK_INT >= 30
                ? getDisplay()
                : getWindowManager().getDefaultDisplay();
        float best = 0;
        if (display != null) {
            for (android.view.Display.Mode mode : display.getSupportedModes()) {
                best = Math.max(best, mode.getRefreshRate());
            }
        }
        return best;
    }

    /** Version of the bundled engine, used by its native mod loader. */
    public String versionName() {
        return "1.0.9";
    }

    public String packageId() { return getPackageName(); }

    /** BIOMERIA's updater is the only APK update channel for the embedded engine. */
    public boolean releaseBuild() {
        return false;
    }

    public boolean installUpdate(String name) {
        return false;
    }

    /** The Android Keystore key the account's tokens are sealed with; it never leaves the
     * Keystore. */
    private static final String SECRET_KEY = "starling-account";

    private static SecretKey secretKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        Key key = store.getKey(SECRET_KEY, null);
        if (key instanceof SecretKey) {
            return (SecretKey) key;
        }
        KeyGenerator generator =
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(SECRET_KEY,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    /** `data` sealed with the Keystore key (AES-GCM): the IV's length, the IV, then the
     * ciphertext and its tag. Null when the Keystore refused. */
    public byte[] sealSecret(byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey());
            byte[] iv = cipher.getIV();
            byte[] sealed = cipher.doFinal(data);
            byte[] out = new byte[1 + iv.length + sealed.length];
            out[0] = (byte) iv.length;
            System.arraycopy(iv, 0, out, 1, iv.length);
            System.arraycopy(sealed, 0, out, 1 + iv.length, sealed.length);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** What sealSecret sealed, or null when it was not sealed here (or was changed). */
    public byte[] openSecret(byte[] sealed) {
        try {
            int ivLength = sealed[0] & 0xFF;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey(),
                    new GCMParameterSpec(128, sealed, 1, ivLength));
            return cipher.doFinal(sealed, 1 + ivLength, sealed.length - 1 - ivLength);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    /** Packed device battery & local time status for the in-game corner HUD. */
    public int deviceHudStatus() {
        int pct = -1;
        boolean charging = false;
        BatteryManager bm = (BatteryManager) getSystemService(Context.BATTERY_SERVICE);
        if (bm != null) {
            int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (cap >= 0 && cap <= 100) {
                pct = cap;
            }
            charging = bm.isCharging()
                    || bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
                            == BatteryManager.BATTERY_STATUS_CHARGING;
        }
        if (pct < 0) {
            Intent intent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) {
                    pct = Math.max(0, Math.min(100, Math.round(level * 100.0f / scale)));
                }
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0) {
                    charging = true;
                }
            }
        }
        boolean use24h = DateFormat.is24HourFormat(this);
        int hour = 0;
        int minute = 0;
        boolean validTime = false;
        try {
            Calendar cal = Calendar.getInstance();
            hour = cal.get(Calendar.HOUR_OF_DAY);
            minute = cal.get(Calendar.MINUTE);
            validTime = true;
        } catch (RuntimeException ignored) {
            validTime = false;
        }
        int pctByte = (pct >= 0 && pct <= 100) ? pct : 0xFF;
        return pctByte
                | ((charging ? 1 : 0) << 8)
                | ((use24h ? 1 : 0) << 9)
                | ((hour & 0x1F) << 10)
                | ((minute & 0x3F) << 15)
                | ((validTime ? 1 : 0) << 21);
    }
}
