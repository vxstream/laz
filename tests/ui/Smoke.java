import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;

/** Дым-тест кода ПОСЛЕ R8: запуск, импорт подписки по ссылке, сериализация, JNI, старт VPN-сервиса. */
@RunWith(Smoke.Runner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = 35, qualifiers = "ru-w411dp-h891dp-xhdpi")
public class Smoke {
    /** После R8 классы kotlinx связаны теснее, чем рассчитывает Robolectric: грузим их все одним загрузчиком. */
    public static class Runner extends RobolectricTestRunner {
        public Runner(Class<?> c) throws org.junit.runners.model.InitializationError { super(c); }
        @Override protected org.robolectric.internal.bytecode.InstrumentationConfiguration createClassLoaderConfig(org.junit.runners.model.FrameworkMethod m) {
            org.robolectric.internal.bytecode.InstrumentationConfiguration c = super.createClassLoaderConfig(m);
            try { for (java.lang.reflect.Field f : c.getClass().getDeclaredFields()) { f.setAccessible(true); Object v = f.get(c); if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getName().contains("NotAcquire") && v instanceof com.google.common.collect.ImmutableSet) { java.util.LinkedHashSet<Object> n = new java.util.LinkedHashSet<>((java.util.Set<?>) v); n.removeIf(x -> x.toString().startsWith("kotlin")); f.set(c, com.google.common.collect.ImmutableSet.copyOf(n)); } } } catch (Exception e) { throw new RuntimeException(e); }
            return c;
        }
    }
    static void run(long ms) throws Exception { long e = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < e) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); Thread.sleep(4); } }
    static void shot(android.app.Activity a, String n) throws Exception { android.view.View v = a.getWindow().getDecorView(); Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888); v.draw(new android.graphics.Canvas(b)); try (FileOutputStream o = new FileOutputStream("/var/tmp/w/rob/out/" + n + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); } System.out.println("shot " + n); }
    static void tap(android.app.Activity a, float fx, float fy) throws Exception { android.view.View v = a.getWindow().getDecorView(); long t = android.os.SystemClock.uptimeMillis(); for (int act : new int[]{0, 1}) { v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + act * 40, act, v.getWidth() * fx, v.getHeight() * fy, 0)); run(60); } }
    @Test public void smoke() throws Exception {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Class<? extends android.app.Activity> k = (Class) Class.forName("app.laz.MainActivity");
        ActivityController<? extends android.app.Activity> c = Robolectric.buildActivity(k, new Intent(Intent.ACTION_VIEW, Uri.parse("hiddify://import/http://127.0.0.1:7100/sub#x"))).setup();
        android.app.Activity a = c.get(); run(5000); shot(a, "min-home"); tap(a, .5f, .955f); run(1500); shot(a, "min-servers"); tap(a, .83f, .955f); run(1200); tap(a, .4f, .11f); run(1500); shot(a, "min-look");
        File f = new File(a.getFilesDir(), "laz.json"); String s = Files.readString(f.toPath()); System.out.println("laz.json " + s.length() + " " + s.substring(0, 300)); System.out.println("ping.json " + Files.readString(new File(a.getFilesDir(), "ping.json").toPath()).substring(0, 200));
        ServiceController<?> sv = Robolectric.buildService((Class) Class.forName("app.laz.vpn.LazVpnService")).create(); sv.withIntent(new Intent("app.laz.START")).startCommand(0, 1); run(1500);
        android.app.Notification n = shadowOf(a.getSystemService(android.app.NotificationManager.class)).getNotification(1); System.out.println("notification: " + (n == null ? null : n.extras.getCharSequence("android.title") + " / " + n.extras.getCharSequence("android.text")));
    }
}
