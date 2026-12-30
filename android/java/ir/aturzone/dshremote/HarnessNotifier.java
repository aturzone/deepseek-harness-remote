package ir.aturzone.dshremote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import java.util.Arrays;
import java.util.List;

/**
 * Shows the {@link HarnessNotices} of a server, one notification for each session, and takes them away when the user is
 * back. They have the title of the session, if the user allows that, and the name of the server, and nothing else.
 */
final class HarnessNotifier {
    private static final String CHANNEL_NEEDS = "needs";
    private static final String CHANNEL_ENDED = "ended";
    private static final int ID = 1;
    private static final int SUMMARY_ID = 2;

    private final Context app;
    private final NotificationManager manager;

    HarnessNotifier(Context app) {
        this.app = app;
        this.manager = app.getSystemService(NotificationManager.class);
    }

    /** Whether the user turned notifications on here and in Android. */
    boolean wanted() { return Store.parseBook(Store.savedBook(app)).notify && manager.areNotificationsEnabled(); }

    /** Android shows the channels in its settings from now on, so the user can change each. */
    static void createChannels(Context context) {
        NotificationChannel needs = new NotificationChannel(CHANNEL_NEEDS, context.getString(R.string.channel_needs),
                NotificationManager.IMPORTANCE_HIGH);
        needs.setDescription(context.getString(R.string.channel_needs_about));
        NotificationChannel ended = new NotificationChannel(CHANNEL_ENDED, context.getString(R.string.channel_ended),
                NotificationManager.IMPORTANCE_DEFAULT);
        ended.setDescription(context.getString(R.string.channel_ended_about));
        context.getSystemService(NotificationManager.class).createNotificationChannels(Arrays.asList(needs, ended));
    }

    void post(long serverId, List<HarnessNotices.Notice> notices) {
        Store.ParsedBook book = Store.parseBook(Store.savedBook(app));
        String server = "";
        for (Store.BookServer saved : book.servers) if (saved.id == serverId) server = saved.name;
        // The server was removed in the meantime.
        if (server.isEmpty() || !book.notify || !manager.areNotificationsEnabled()) return;
        createChannels(app);
        boolean hide = Boolean.TRUE.equals(book.titlesHidden());
        for (HarnessNotices.Notice notice : notices) {
            String channel = notice.kind == HarnessNotices.Kind.NEEDS ? CHANNEL_NEEDS : CHANNEL_ENDED;
            PendingIntent open = Links.pending(app, Links.Action.OPEN, serverId, notice.session, "");
            Notification shown = base(channel, serverId, server, open).setContentTitle(notice.title(hide))
                    .setContentText(notice.text())
                    .setPublicVersion(base(channel, serverId, server, open).setContentTitle(notice.title(true))
                            .setContentText(notice.text()).build())
                    .build();
            manager.notify(tag(serverId) + notice.session, ID, shown);
        }
        int count = count(serverId);
        if (count < 2) return;
        Notification summary = base(CHANNEL_ENDED, serverId, server, Links.pending(app, Links.Action.OPEN, serverId, "", ""))
                .setContentTitle(count + " sessions").setGroupSummary(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC).build();
        manager.notify(tag(serverId), SUMMARY_ID, summary);
    }

    private Notification.Builder base(String channel, long serverId, String server, PendingIntent open) {
        return new Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_dsh_terminal).setSubText(server)
                .setContentIntent(open).setAutoCancel(true).setGroup(tag(serverId))
                .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setCategory(Notification.CATEGORY_STATUS);
    }

    /** The user sees the sessions of the server. */
    void clear(long serverId) {
        for (StatusBarNotification shown : manager.getActiveNotifications()) {
            if (of(shown, serverId)) manager.cancel(shown.getTag(), shown.getId());
        }
    }

    private int count(long serverId) {
        int count = 0;
        for (StatusBarNotification shown : manager.getActiveNotifications()) {
            if (shown.getId() == ID && of(shown, serverId)) count++;
        }
        return count;
    }

    private static boolean of(StatusBarNotification shown, long serverId) {
        return shown.getTag() != null && shown.getTag().startsWith(tag(serverId));
    }

    private static String tag(long serverId) { return serverId + "/"; }
}
