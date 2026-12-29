package ir.aturzone.dshremote;

import java.util.Locale;

/**
 * The native protocol of one harness, for one server. An adapter owns authentication and transport, and turns the
 * protocol into the shared model: {@link SessionMerge.Batch} for workspaces, sessions and status, {@link Step} for
 * sign-in and {@link HarnessFailure} for failures. It has no user interface and stores nothing except its cookies.
 * Pure Java.
 *
 * <p>Methods block and run on one worker thread. {@link Events} arrive on a transport thread and must return at once.
 */
interface HarnessAdapter {
    /** What sign-in needs next. */
    enum Step {
        CHECKING,
        READY,
        /** A user name and password. */
        PASSWORD,
        /** A login link from the harness. */
        LINK,
        /** An approval on the server. */
        PAIRING,
        FAILED;

        String wire() { return name().toLowerCase(Locale.ROOT); }
    }

    final class SignIn {
        final Step step;
        /** A {@link HarnessFailure}, or {@link HarnessFailure#NONE}. */
        final int failure;
        /** For {@link Step#PASSWORD} the scheme that will carry the password; otherwise a short code or empty. */
        final String detail;

        SignIn(Step step, int failure, String detail) {
            this.step = step;
            this.failure = failure;
            this.detail = detail == null ? "" : detail;
        }
    }

    interface Events {
        void onBatch(SessionMerge.Batch batch);

        /** The session list may have changed in a way that no batch reports. */
        void onStale();

        /** Updates stopped. This is the last event of one {@link #follow}. */
        void onDropped(int failure);
    }

    /** Events of one {@link #openChat}. */
    interface ChatEvents {
        /** The whole transcript as it is now. The first one answers {@link #openChat}. */
        void onChat(ChatDecode.View view);

        /** Updates of this chat stopped, while the connection goes on. This is the last event. */
        void onChatLost(int failure);
    }

    /** Events of one {@link #openAsks}. */
    interface AskEvents {
        /** The server accepted the subscription. Every request that waits comes right after this. */
        void onAsksReady();

        /** A request that waits for the user. After a new subscription it comes again with the same id. */
        void onAsk(Ask ask);

        /** The server does not wait for this request any more. The client that answered does not get this event. */
        void onAskEnded(String id);

        /** Updates stopped, while the connection goes on. This is the last event. */
        void onAsksLost(int failure);
    }

    /** Find out what sign-in needs. A login link is single-use: it is redeemed here at most once. */
    SignIn open(String link) throws HarnessFailure.HarnessException;

    /** Answer {@link Step#PASSWORD}. Does not keep the password. */
    SignIn signIn(String user, String password) throws HarnessFailure.HarnessException;

    /** Every session of the server. */
    SessionMerge.Batch sessions() throws HarnessFailure.HarnessException;

    /** Create a session in a workspace, or in the default one for an empty id. Returns its id. */
    String create(String workspaceId) throws HarnessFailure.HarnessException;

    /** Start live updates. Returns when the server has accepted the connection. */
    void follow(Events events) throws HarnessFailure.HarnessException;

    /** Stop live updates. No event arrives after this returns. */
    void unfollow();

    /**
     * Follow one session on the connection of {@link #follow}, in place of the session that was open before. No event
     * of the earlier one arrives after this returns.
     */
    void openChat(String sessionId, ChatEvents events) throws HarnessFailure.HarnessException;

    /** Stop following the open session. Its work goes on. */
    void closeChat();

    /**
     * Get the approvals and questions of one session on the connection of {@link #follow}, in place of an earlier
     * call. The server counts this client as one that can answer, so keep it open only while a user sees the session.
     */
    void openAsks(String sessionId, AskEvents events) throws HarnessFailure.HarnessException;

    /** The user does not see the session any more. A request that waits goes on waiting. */
    void closeAsks();

    /**
     * Answer a request of the current {@link #openAsks}. Only its next subscription tells whether an answer counted
     * when this fails.
     */
    void answer(Ask ask, Ask.Reply reply) throws HarnessFailure.HarnessException;

    /**
     * Send a message. The server accepts each {@code requestId} once, so a call whose answer was lost can be repeated.
     */
    void prompt(String sessionId, String text, String requestId) throws HarnessFailure.HarnessException;

    /** Stop the turn that runs in a session. */
    void cancel(String sessionId) throws HarnessFailure.HarnessException;

    /** The address that answers, which can be https for a saved http address. */
    String address();
}
