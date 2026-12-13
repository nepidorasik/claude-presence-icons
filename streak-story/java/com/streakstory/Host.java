package com.streakstory;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/**
 * The mod's PluginContext, called by method name.
 *
 * The documentation names the methods but not every parameter type (is an action a Runnable or
 * the mod's own interface? is PluginContext a class or an interface?). Binding by name and
 * argument count lets one prebuilt .mtp work either way; an action is handed over as a proxy
 * of whatever interface the mod expects. Only the documented API is used.
 */
final class Host {
    private static final String TAG = "streak.story";

    private final Object ctx;
    private final Class<?> api;
    private final Context app;
    private final Map<String, Method> methods = new HashMap<String, Method>();
    final Handler main = new Handler(Looper.getMainLooper());

    private Host(Object ctx, Class<?> api, Context app) {
        this.ctx = ctx;
        this.api = api;
        this.app = app;
    }

    static Host attach(Object plugin, Context app) {
        for (Class<?> k = plugin.getClass(); k != null; k = k.getSuperclass()) {
            try {
                Method m = k.getDeclaredMethod("host");
                m.setAccessible(true);
                return new Host(m.invoke(plugin), m.getReturnType(), app);
            } catch (NoSuchMethodException next) {
                // keep walking up to Plugin
            } catch (Throwable t) {
                Log.w(TAG, "host() failed", t);
                break;
            }
        }
        return new Host(null, null, app);
    }

    void log(String line) {
        if (call("log", line) == FAILED) Log.i(TAG, line);
    }

    void addSettingsRow(String title, String detail, Runnable action) {
        call("addSettingsRow", title, detail, action);
    }

    void showWindow(String title, String message) {
        if (call("showWindow", title, message) == FAILED) toast(title + "\n" + message);
    }

    void offer(String label, Runnable action) {
        call("offer", label, action);
    }

    void progress(String what, int percent) {
        call("progress", what, percent);
    }

    void progressGone() {
        call("progressGone");
    }

    Activity screen() {
        Object a = call("screen");
        return a instanceof Activity ? (Activity) a : null;
    }

    void away(final String what, final Runnable work) {
        Runnable guarded = new Runnable() {
            @Override public void run() {
                try {
                    work.run();
                } catch (Throwable t) {
                    log(what + ": " + t);
                }
            }
        };
        if (call("away", what, guarded) == FAILED) new Thread(guarded, "streak.story " + what).start();
    }

    SharedPreferences prefs() {
        Object p = call("prefs");
        if (p instanceof SharedPreferences) return (SharedPreferences) p;
        return app.getSharedPreferences("plugin_streak.story", Context.MODE_PRIVATE);
    }

    void onMain(Runnable r) {
        main.post(r);
    }

    void toast(final String text) {
        main.post(new Runnable() {
            @Override public void run() {
                Toast.makeText(app, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------------------------------------------------------------------------------------

    private static final Object FAILED = new Object();

    private Object call(String name, Object... args) {
        if (ctx == null) return FAILED;
        Method m = method(name, args.length);
        if (m == null) {
            Log.w(TAG, "PluginContext has no " + name + "/" + args.length);
            return FAILED;
        }
        Class<?>[] types = m.getParameterTypes();
        Object[] real = new Object[args.length];
        for (int i = 0; i < args.length; i++) real[i] = adapt(args[i], types[i]);
        try {
            return m.invoke(ctx, real);
        } catch (InvocationTargetException e) {
            Log.w(TAG, name + " threw", e.getCause());
        } catch (Throwable t) {
            Log.w(TAG, name + " failed", t);
        }
        return FAILED;
    }

    private Method method(String name, int arity) {
        String key = name + "/" + arity;
        if (methods.containsKey(key)) return methods.get(key);
        Method found = null;
        if (api != null) found = pick(api.getMethods(), name, arity);
        for (Class<?> k = ctx.getClass(); found == null && k != null; k = k.getSuperclass()) {
            found = pick(k.getDeclaredMethods(), name, arity);
        }
        if (found != null) {
            try {
                found.setAccessible(true);
            } catch (Throwable ignored) {
                // public API methods do not need it
            }
        }
        methods.put(key, found);
        return found;
    }

    private static Method pick(Method[] all, String name, int arity) {
        for (Method m : all) {
            if (m.getName().equals(name) && m.getParameterTypes().length == arity) return m;
        }
        return null;
    }

    private static Object adapt(Object value, Class<?> type) {
        if (value == null || type.isInstance(value)) return value;
        if (value instanceof Runnable && type.isInterface()) {
            final Runnable r = (Runnable) value;
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method m, Object[] a) {
                    if (m.getDeclaringClass() == Object.class) {
                        if (m.getName().equals("equals")) return proxy == a[0];
                        if (m.getName().equals("hashCode")) return System.identityHashCode(proxy);
                        return "streak.story action";
                    }
                    r.run();
                    return zero(m.getReturnType());
                }
            });
        }
        return value;
    }

    private static Object zero(Class<?> t) {
        if (!t.isPrimitive() || t == void.class) return null;
        if (t == boolean.class) return Boolean.FALSE;
        if (t == char.class) return (char) 0;
        if (t == long.class) return 0L;
        if (t == float.class) return 0f;
        if (t == double.class) return 0d;
        if (t == byte.class) return (byte) 0;
        if (t == short.class) return (short) 0;
        return 0;
    }
}
