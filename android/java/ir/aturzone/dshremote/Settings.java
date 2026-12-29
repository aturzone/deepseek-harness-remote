package ir.aturzone.dshremote;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Typed application settings stored in the private {@code settings} SharedPreferences file.
 * Defaults follow the v0.0.3 plan: overlay {@code translate}, asset interception {@code on},
 * voice enabled with history kept, widget titles shown, voice language {@code fa}. Unknown or
 * malformed stored values fall back to defaults. No secret is stored here.
 */
final class Settings {
    static final String PREFERENCES = "settings";
    static final String KEY_OVERLAY_MODE = "overlayMode";
    static final String KEY_ASSETS_INTERCEPT = "assetsIntercept";
    static final String KEY_ASSETS_BUDGET_MB = "assetsBudgetMb";
    static final String KEY_WIFI_PREFETCH = "wifiPrefetch";
    static final String KEY_VOICE_ENABLED = "voiceEnabled";
    static final String KEY_KEEP_VOICE_HISTORY = "keepVoiceHistory";
    static final String KEY_WIDGET_HIDE_TITLES = "widgetHideTitles";
    static final String KEY_VOICE_LANG = "voiceLang";

    static final String DEFAULT_OVERLAY_MODE = "translate";
    static final String DEFAULT_ASSETS_INTERCEPT = "on";
    static final int DEFAULT_ASSETS_BUDGET_MB = 150;
    static final boolean DEFAULT_WIFI_PREFETCH = true;
    static final boolean DEFAULT_VOICE_ENABLED = true;
    static final boolean DEFAULT_KEEP_VOICE_HISTORY = true;
    static final boolean DEFAULT_WIDGET_HIDE_TITLES = false;
    static final String DEFAULT_VOICE_LANG = "fa";

    enum OverlayMode {
        TRANSLATE("translate"),
        ONTOP("ontop"),
        SWAP("swap");

        final String value;

        OverlayMode(String value) {
            this.value = value;
        }

        static OverlayMode parse(String value) {
            if ("ontop".equals(value)) return ONTOP;
            if ("swap".equals(value)) return SWAP;
            return TRANSLATE;
        }
    }

    enum AssetsIntercept {
        ON("on"),
        METERED_ONLY("metered-only"),
        OFF("off");

        final String value;

        AssetsIntercept(String value) {
            this.value = value;
        }

        static AssetsIntercept parse(String value) {
            if ("metered-only".equals(value)) return METERED_ONLY;
            if ("off".equals(value)) return OFF;
            return ON;
        }
    }

    interface Listener {
        /** A setting changed; {@code key} is the unprefixed key name. */
        void onSettingsChanged(String key);
    }

    private static volatile Settings instance;

    private final Context context;
    private final SharedPreferences preferences;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private Settings(Context context) {
        this.context = context.getApplicationContext();
        this.preferences = this.context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    static Settings get(Context context) {
        Settings result = instance;
        if (result == null) {
            synchronized (Settings.class) {
                result = instance;
                if (result == null) {
                    result = new Settings(context);
                    instance = result;
                }
            }
        }
        return result;
    }

    Context context() {
        return context;
    }

    void addListener(Listener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    void removeListener(Listener listener) {
        if (listener != null) listeners.remove(listener);
    }

    OverlayMode overlayMode() {
        return OverlayMode.parse(preferences.getString(KEY_OVERLAY_MODE, DEFAULT_OVERLAY_MODE));
    }

    void setOverlayMode(OverlayMode mode) {
        OverlayMode value = mode == null ? OverlayMode.TRANSLATE : mode;
        if (preferences.getString(KEY_OVERLAY_MODE, DEFAULT_OVERLAY_MODE).equals(value.value)) return;
        preferences.edit().putString(KEY_OVERLAY_MODE, value.value).apply();
        notifyChanged(KEY_OVERLAY_MODE);
    }

    AssetsIntercept assetsIntercept() {
        return AssetsIntercept.parse(preferences.getString(KEY_ASSETS_INTERCEPT, DEFAULT_ASSETS_INTERCEPT));
    }

    void setAssetsIntercept(AssetsIntercept mode) {
        AssetsIntercept value = mode == null ? AssetsIntercept.ON : mode;
        if (preferences.getString(KEY_ASSETS_INTERCEPT, DEFAULT_ASSETS_INTERCEPT).equals(value.value)) return;
        preferences.edit().putString(KEY_ASSETS_INTERCEPT, value.value).apply();
        notifyChanged(KEY_ASSETS_INTERCEPT);
    }

    int assetsBudgetMb() {
        int value = preferences.getInt(KEY_ASSETS_BUDGET_MB, DEFAULT_ASSETS_BUDGET_MB);
        return clampBudget(value);
    }

    void setAssetsBudgetMb(int value) {
        int next = clampBudget(value);
        if (preferences.getInt(KEY_ASSETS_BUDGET_MB, DEFAULT_ASSETS_BUDGET_MB) == next) return;
        preferences.edit().putInt(KEY_ASSETS_BUDGET_MB, next).apply();
        notifyChanged(KEY_ASSETS_BUDGET_MB);
    }

    boolean wifiPrefetch() {
        return preferences.getBoolean(KEY_WIFI_PREFETCH, DEFAULT_WIFI_PREFETCH);
    }

    void setWifiPrefetch(boolean value) {
        if (preferences.getBoolean(KEY_WIFI_PREFETCH, DEFAULT_WIFI_PREFETCH) == value) return;
        preferences.edit().putBoolean(KEY_WIFI_PREFETCH, value).apply();
        notifyChanged(KEY_WIFI_PREFETCH);
    }

    boolean voiceEnabled() {
        return preferences.getBoolean(KEY_VOICE_ENABLED, DEFAULT_VOICE_ENABLED);
    }

    void setVoiceEnabled(boolean value) {
        if (preferences.getBoolean(KEY_VOICE_ENABLED, DEFAULT_VOICE_ENABLED) == value) return;
        preferences.edit().putBoolean(KEY_VOICE_ENABLED, value).apply();
        notifyChanged(KEY_VOICE_ENABLED);
    }

    boolean keepVoiceHistory() {
        return preferences.getBoolean(KEY_KEEP_VOICE_HISTORY, DEFAULT_KEEP_VOICE_HISTORY);
    }

    void setKeepVoiceHistory(boolean value) {
        if (preferences.getBoolean(KEY_KEEP_VOICE_HISTORY, DEFAULT_KEEP_VOICE_HISTORY) == value) return;
        preferences.edit().putBoolean(KEY_KEEP_VOICE_HISTORY, value).apply();
        notifyChanged(KEY_KEEP_VOICE_HISTORY);
    }

    boolean widgetHideTitles() {
        return preferences.getBoolean(KEY_WIDGET_HIDE_TITLES, DEFAULT_WIDGET_HIDE_TITLES);
    }

    void setWidgetHideTitles(boolean value) {
        if (preferences.getBoolean(KEY_WIDGET_HIDE_TITLES, DEFAULT_WIDGET_HIDE_TITLES) == value) return;
        preferences.edit().putBoolean(KEY_WIDGET_HIDE_TITLES, value).apply();
        notifyChanged(KEY_WIDGET_HIDE_TITLES);
    }

    String voiceLang() {
        String value = preferences.getString(KEY_VOICE_LANG, DEFAULT_VOICE_LANG);
        return normalizeLang(value);
    }

    void setVoiceLang(String lang) {
        String next = normalizeLang(lang);
        if (preferences.getString(KEY_VOICE_LANG, DEFAULT_VOICE_LANG).equals(next)) return;
        preferences.edit().putString(KEY_VOICE_LANG, next).apply();
        notifyChanged(KEY_VOICE_LANG);
    }

    /** Read one supported setting as canonical text, or null when the key is not a setting. */
    String getSetting(String key) {
        String name = unprefix(key);
        if (KEY_OVERLAY_MODE.equals(name)) return overlayMode().value;
        if (KEY_ASSETS_INTERCEPT.equals(name)) return assetsIntercept().value;
        if (KEY_ASSETS_BUDGET_MB.equals(name)) return Integer.toString(assetsBudgetMb());
        if (KEY_WIFI_PREFETCH.equals(name)) return Boolean.toString(wifiPrefetch());
        if (KEY_VOICE_ENABLED.equals(name)) return Boolean.toString(voiceEnabled());
        if (KEY_KEEP_VOICE_HISTORY.equals(name)) return Boolean.toString(keepVoiceHistory());
        if (KEY_WIDGET_HIDE_TITLES.equals(name)) return Boolean.toString(widgetHideTitles());
        if (KEY_VOICE_LANG.equals(name)) return voiceLang();
        return null;
    }

    /**
     * Apply one {@code OP_SETTING} key/value pair. Returns false for unknown keys or invalid values
     * so the host can route UI keys to the store kv table instead.
     */
    boolean setSetting(String key, String value) {
        String name = unprefix(key);
        if (value == null) return false;
        String text = value.trim();
        switch (name) {
            case KEY_OVERLAY_MODE:
                if (!"translate".equals(text) && !"ontop".equals(text) && !"swap".equals(text)) return false;
                setOverlayMode(OverlayMode.parse(text));
                return true;
            case KEY_ASSETS_INTERCEPT:
                if (!"on".equals(text) && !"metered-only".equals(text) && !"off".equals(text)) return false;
                setAssetsIntercept(AssetsIntercept.parse(text));
                return true;
            case KEY_ASSETS_BUDGET_MB:
                try {
                    int parsed = Integer.parseInt(text);
                    if (parsed < 32 || parsed > 1024) return false;
                    setAssetsBudgetMb(parsed);
                    return true;
                } catch (NumberFormatException invalid) {
                    return false;
                }
            case KEY_WIFI_PREFETCH:
                Boolean wifi = parseBoolean(text);
                if (wifi == null) return false;
                setWifiPrefetch(wifi);
                return true;
            case KEY_VOICE_ENABLED:
                Boolean voice = parseBoolean(text);
                if (voice == null) return false;
                setVoiceEnabled(voice);
                return true;
            case KEY_KEEP_VOICE_HISTORY:
                Boolean history = parseBoolean(text);
                if (history == null) return false;
                setKeepVoiceHistory(history);
                return true;
            case KEY_WIDGET_HIDE_TITLES:
                Boolean hide = parseBoolean(text);
                if (hide == null) return false;
                setWidgetHideTitles(hide);
                return true;
            case KEY_VOICE_LANG:
                String lower = text.toLowerCase(Locale.ROOT);
                if (!"fa".equals(lower) && !"en".equals(lower)) return false;
                setVoiceLang(lower);
                return true;
            default:
                return false;
        }
    }

    /** All settings as deterministic {@code key=value} lines for diagnostics and query replies. */
    String exportPairs() {
        StringBuilder out = new StringBuilder();
        appendPair(out, KEY_OVERLAY_MODE, overlayMode().value);
        appendPair(out, KEY_ASSETS_INTERCEPT, assetsIntercept().value);
        appendPair(out, KEY_ASSETS_BUDGET_MB, Integer.toString(assetsBudgetMb()));
        appendPair(out, KEY_WIFI_PREFETCH, Boolean.toString(wifiPrefetch()));
        appendPair(out, KEY_VOICE_ENABLED, Boolean.toString(voiceEnabled()));
        appendPair(out, KEY_KEEP_VOICE_HISTORY, Boolean.toString(keepVoiceHistory()));
        appendPair(out, KEY_WIDGET_HIDE_TITLES, Boolean.toString(widgetHideTitles()));
        appendPair(out, KEY_VOICE_LANG, voiceLang());
        return out.toString();
    }

    private static void appendPair(StringBuilder out, String key, String value) {
        if (out.length() > 0) out.append('\n');
        out.append(key).append('=').append(value);
    }

    private static Boolean parseBoolean(String text) {
        if ("true".equalsIgnoreCase(text) || "1".equals(text) || "on".equalsIgnoreCase(text)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(text) || "0".equals(text) || "off".equalsIgnoreCase(text)) return Boolean.FALSE;
        return null;
    }

    private static String normalizeLang(String value) {
        if (value == null) return DEFAULT_VOICE_LANG;
        String lower = value.trim().toLowerCase(Locale.ROOT);
        if ("en".equals(lower) || "fa".equals(lower)) return lower;
        return DEFAULT_VOICE_LANG;
    }

    private static int clampBudget(int value) {
        if (value < 32) return 32;
        if (value > 1024) return 1024;
        return value;
    }

    private static String unprefix(String key) {
        if (key == null) return "";
        String trimmed = key.trim();
        return trimmed.startsWith("settings.") ? trimmed.substring("settings.".length()) : trimmed;
    }

    private void notifyChanged(String key) {
        for (Listener listener : listeners) {
            try {
                listener.onSettingsChanged(key);
            } catch (RuntimeException ignored) {
                // One listener must not prevent the remaining listeners from observing the change.
            }
        }
    }

    /** List of supported setting names, for host-side settings pages. */
    static List<String> keys() {
        List<String> out = new ArrayList<>();
        out.add(KEY_OVERLAY_MODE);
        out.add(KEY_ASSETS_INTERCEPT);
        out.add(KEY_ASSETS_BUDGET_MB);
        out.add(KEY_WIFI_PREFETCH);
        out.add(KEY_VOICE_ENABLED);
        out.add(KEY_KEEP_VOICE_HISTORY);
        out.add(KEY_WIDGET_HIDE_TITLES);
        out.add(KEY_VOICE_LANG);
        return out;
    }
}
