package ir.aturzone.dshremote;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.bloodlang.ui.BloodView;

/**
 * Hosts the Blood user interface and the web pages of the DSH servers. Blood owns the server list, all
 * native screens and their state; this class carries out its requests and reports what happened.
 */
public final class MainActivity extends Activity implements NativeBridge.Host, WebPages.Events {
    private static final int REQUEST_SCAN = 103;
    private static final int REQUEST_NOTIFY = 104;
    private static final String STATE_FRONT = "front";

    static {
        System.loadLibrary("dshremote");
    }

    private BloodView blood;
    private WebLayer layer;
    private ShellDock dock;
    private WebPages pages;
    private FilePicker filePicker;
    private MicrophoneGate microphone;
    private HarnessHost harness;
    /** Null until the first voice request, so an app launch does nothing for voice typing. */
    private VoiceController voice;
    private boolean started;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        drawBehindBars(this);
        NativeBridge.attach(this, this);

        ShellDock.Mode mode = ShellDock.Mode.parse(Settings.get(this).overlayMode().value);
        dock = new ShellDock(this, mode, new ShellDock.Listener() {
            @Override
            public void onPrepare(ShellDock.Dock to, int seq) {
                post(Contract.ON_DOCK, to.prepareText(seq));
            }

            @Override
            public void onSettled(ShellDock.Dock at) {
                post(Contract.ON_DOCK, at.settledText());
            }
        });
        layer = new WebLayer(this);
        blood = new BloodView(this, BloodView.Blending.SRGB, ShellDock.surfaceMode(mode));
        // A fixed id lets Android hand the saved Blood state to the recreated view.
        blood.setId(R.id.blood);
        blood.setDarkStatusBarIcons(false);
        // The dock owns the layer order: pages, scrim, then the one BloodView.
        dock.attach(layer, blood);
        layer.setOnApplyWindowInsetsListener((view, insets) -> {
            padForBars(layer, insets);
            return insets;
        });
        setContentView(dock);

        filePicker = new FilePicker(this);
        microphone = new MicrophoneGate(this);
        pages = new WebPages(this, layer, filePicker, microphone, this);
        harness = new HarnessHost(this, this::post);
        long front = state == null ? 0 : state.getLong(STATE_FRONT);
        if (front != 0) post(NativeBridge.ON_REOPEN, String.valueOf(front));
        // With a saved state this is the intent of an earlier start.
        if (state == null) openLink(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openLink(intent);
    }

    /** Go where a home-screen widget points. Any other intent only opens the app. */
    private void openLink(Intent intent) {
        Set<Long> saved = new HashSet<>();
        for (Store.BookServer server : Store.parseBook(Store.savedBook(this)).servers) saved.add(server.id);
        Links.LinkTarget target = Links.fromIntent(this, intent, Links.among(saved));
        if (target != null) post(Contract.ON_LINK, Links.eventText(target));
    }

    /** Let the window cover the area of the status and navigation bars. */
    static void drawBehindBars(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.getWindow().setDecorFitsSystemWindows(false);
        } else {
            activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        activity.getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    }

    /** Keep the content of `view` clear of the system bars, the camera cutout and the keyboard. */
    static void padForBars(View view, WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets covered = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            view.setPadding(covered.left, covered.top, covered.right, covered.bottom);
        } else {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        harness.appShown(true);
        showHarness();
        if (voice != null) voice.setVisible(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        pages.onResume();
    }

    @Override
    protected void onPause() {
        pages.onPause();
        if (voice != null) voice.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        started = false;
        // Before the connection forgets which requests wait.
        if (!isChangingConfigurations()) harness.appShown(false);
        showHarness();
        if (voice != null) voice.setVisible(false);
        pages.onStop();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong(STATE_FRONT, pages.frontId());
    }

    @Override
    protected void onDestroy() {
        NativeBridge.detach(this);
        if (voice != null) voice.destroy();
        harness.destroy();
        pages.destroy();
        super.onDestroy();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (voice != null) voice.onTrim(level);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event);
        boolean released = event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled();
        if (dock != null && dock.isPanel()) {
            if (released) dock.onBack();
        } else if (layer.isFront()) {
            if (released) pages.back();
        } else if (!blood.dispatchKeyEvent(event) && released) {
            // Finishing would end the pages that are kept open.
            moveTaskToBack(true);
        }
        return true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FilePicker.REQUEST_CODE) {
            filePicker.onResult(resultCode, data);
        } else if (requestCode == REQUEST_SCAN && resultCode == RESULT_OK && data != null) {
            String text = data.getStringExtra(ScanActivity.EXTRA_TEXT);
            if (text != null) post(NativeBridge.ON_SCANNED, text);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == MicrophoneGate.REQUEST_CODE || requestCode == MicrophoneGate.VOICE_REQUEST_CODE) {
            microphone.onResult();
        } else if (requestCode == REQUEST_NOTIFY) {
            tellNotify();
        }
    }

    // Requests from Blood

    @Override
    public void onRequest(int op, long id, String a, String b) {
        switch (op) {
            case NativeBridge.OPEN:
                harness.prewarm(0, "");
                pages.open(id, b);
                break;
            // Blood closes a server when it was removed or got another address.
            case NativeBridge.CLOSE:
                harness.disconnect(id, true);
                pages.close(id, false);
                break;
            case NativeBridge.CLOSE_CLEAR_HOST:
                harness.disconnect(id, true);
                pages.close(id, true);
                clearHost(a);
                break;
            case NativeBridge.CLOSE_CLEAR_ALL:
                harness.disconnect(id, true);
                pages.close(id, true);
                SiteData.clearAll(this);
                break;
            case NativeBridge.RETRY:
                pages.retry(id);
                break;
            case NativeBridge.RELOAD:
                pages.reload(id);
                break;
            case NativeBridge.CANCEL:
                pages.cancel(id);
                break;
            case NativeBridge.SCAN:
                startActivityForResult(new Intent(this, ScanActivity.class), REQUEST_SCAN);
                break;
            case NativeBridge.PASTE:
                post(NativeBridge.ON_PASTED, clipboardText());
                break;
            case NativeBridge.BROWSER:
                ExternalLinks.openBrowser(this, Uri.parse(a));
                break;
            case Contract.OP_DOCK: {
                ShellDock.Dock to = ShellDock.Dock.parse(a);
                if (to != null && dock != null) dock.set(to, true);
                break;
            }
            case Contract.OP_DOCK_READY:
                if (dock != null) dock.ready((int) id);
                break;
            case Contract.OP_COPY: {
                ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("DSH server", a));
                android.widget.Toast.makeText(this, "Address copied", android.widget.Toast.LENGTH_SHORT).show();
                break;
            }
            case Contract.OP_CONNECT:
                harness.connect(id, b, a);
                break;
            case Contract.OP_PREWARM:
                harness.prewarm(id, a);
                break;
            case Contract.OP_NOTIFY:
                HarnessNotifier.createChannels(this);
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    // Android asks the user, or answers at once when the user has decided for good.
                    requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY);
                } else {
                    tellNotify();
                }
                break;
            case Contract.OP_LOGIN:
                harness.signIn(id, a, b);
                break;
            case Contract.OP_SYNC:
                harness.refresh(id);
                break;
            case Contract.OP_ROWS:
                pages.hide();
                harness.rows(id, a);
                break;
            case Contract.OP_NEW_SESSION:
                harness.create(id, a);
                break;
            case Contract.OP_OPEN_SESSION:
                harness.openChat(id, a);
                break;
            case Contract.OP_CLOSE_SESSION:
                harness.closeChat(id, a);
                break;
            case Contract.OP_PROMPT:
                harness.prompt(id, a, b);
                break;
            case Contract.OP_PROMPT_AGAIN:
                harness.promptAgain(id, b);
                break;
            case Contract.OP_PROMPT_EDIT:
                harness.editPrompt(id, b);
                break;
            case Contract.OP_PROMPT_REMOVE:
                harness.removePrompt(id, b);
                break;
            case Contract.OP_DRAFT:
                harness.draft(id, a, b);
                break;
            case Contract.OP_ANSWER:
                harness.answer(id, a, b);
                break;
            case Contract.OP_STOP:
                harness.stop(id, a);
                break;
            case Contract.OP_DISCONNECT:
                pages.hide();
                harness.disconnect(id, false);
                break;
            case Contract.OP_OPEN_WEB:
                harness.shareSignIn(id);
                pages.open(id, a);
                break;
            case Contract.OP_BARS:
                setLightBars(id == 1);
                break;
            case Contract.OP_VOICE:
                voice().handle(a);
                break;
            default:
                throw new IllegalArgumentException("Unknown request " + op);
        }
    }

    private VoiceController voice() {
        if (voice != null) return voice;
        voice = new VoiceController(this, microphone, new VoiceController.Listener() {
            @Override
            public void onState(String line) {
                // The screen would turn off while the user speaks, which ends the recording.
                blood.setKeepScreenOn(VoiceEvents.PHASE_LISTENING.equals(VoiceEvents.State.parse(line).phase));
                post(Contract.ON_VOICE, line);
            }

            @Override
            public void onLevel(byte[] levels) {
                // The next one follows at once, so a lost one needs no second try.
                blood.postEvent(Contract.ON_VOICE_LEVEL, levels);
            }

            @Override
            public void onText(boolean finalText, String text) {
                post(Contract.ON_VOICE_TEXT, VoiceEvents.formatText(finalText, text));
            }

            @Override
            public void onImportRequested(String pack) {
                filePicker.openOne(chosen -> {
                    Uri file = chosen == null || chosen.length == 0 ? null : chosen[0];
                    if (voice != null) voice.importFile(pack, file);
                });
            }
        });
        voice.setVisible(started);
        return voice;
    }

    /** Dark icons on both system bars over a light page, light icons over a dark one. */
    @SuppressWarnings("deprecation")
    private void setLightBars(boolean light) {
        blood.setDarkStatusBarIcons(light);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            int flag = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (bars != null) bars.setSystemBarsAppearance(light ? flag : 0, flag);
        } else {
            int flags = blood.getSystemUiVisibility();
            int flag = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            blood.setSystemUiVisibility(light ? flags | flag : flags & ~flag);
        }
    }

    private void tellNotify() {
        boolean allowed = getSystemService(NotificationManager.class).areNotificationsEnabled();
        post(Contract.ON_NOTIFY, allowed ? "on" : "off");
    }

    private void showHarness() { harness.foreground(started && !layer.isFront()); }

    private static void clearHost(String base) {
        try {
            SiteData.clearHost(ServerAddress.parse(base));
        } catch (ServerAddress.InvalidAddressException neverOpened) {
            // Java refuses this address, so no page of it was opened and no data exists.
        }
    }

    private String clipboardText() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return "";
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        return text == null ? "" : text.toString();
    }

    // Events to Blood

    @Override
    public void post(int code, String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        // Before the view is attached, for example for a scan result after recreation, the event waits for it.
        if (!blood.postEvent(code, data)) blood.post(() -> blood.postEvent(code, data));
    }

    @Override
    public void onFrontChanged(boolean web) {
        // Null while the first page is prepared and after onDestroy.
        if (harness != null) harness.foreground(started && !web);
        // A web page has its own microphone button.
        if (web && voice != null) voice.handle("cancel");
        // The Blood surface is docked by translation; it is never hidden, so pages stay visible beside
        // panels and the one surface survives every Home <-> page transition.
        if (dock != null) {
            if (web) {
                if (dock.dock() == ShellDock.Dock.FULL) dock.set(ShellDock.Dock.PARKED, false);
            } else {
                dock.set(ShellDock.Dock.FULL, true);
            }
        }
        blood.setImportantForAccessibility(web
                ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (web) return;
        blood.requestFocus();
        // Its state was kept, but its surface is new: draw the list on it without waiting for input.
        blood.requestFrame();
    }
}
