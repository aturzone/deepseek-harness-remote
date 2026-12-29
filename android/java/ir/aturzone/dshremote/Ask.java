package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Something that a session waits for: an approval, or answers to questions. It knows no harness. An adapter makes it
 * and gets it back with a {@link Reply}; {@code value} fields are for the adapter and are never shown. Pure Java,
 * and it never changes.
 */
final class Ask {
    static final int MAX_QUESTIONS = 8;
    static final int MAX_OPTIONS = 24;
    /** Limits of the texts, in characters. A label is an answer, so a longer one is not cut but {@link #blocked}. */
    static final int MAX_TITLE = 120;
    static final int MAX_LABEL = 300;
    static final int MAX_TEXT = 4_000;
    static final int MAX_DETAIL = 12_000;
    static final int MAX_CUSTOM = 8_000;

    static final char APPROVAL = 'a';
    static final char QUESTIONS = 'q';

    // What an approval can be answered with. The last two exist only if the harness saves such a decision.
    static final char ALLOW = 'y';
    static final char DENY = 'n';
    static final char ALWAYS = 'Y';
    static final char NEVER = 'N';
    /** Questions go back without an answer. */
    static final char DECLINE = 'd';
    /** Answers to all questions. */
    static final char ANSWER = 'r';

    static final class Choice {
        final char code;
        final String value;

        Choice(char code, String value) {
            this.code = code;
            this.value = value;
        }
    }

    static final class Option {
        final String label;
        final String about;
        /** The agent recommends it. It is still the user who picks it. */
        final boolean advised;
        final String value;

        Option(String label, String about, boolean advised, String value) {
            this.label = label;
            this.about = about;
            this.advised = advised;
            this.value = value;
        }
    }

    static final class Question {
        final String header;
        final String text;
        final String detail;
        final boolean many;
        /** Text of the user can take the place of an option, or stand beside several. */
        final boolean free;
        final List<Option> options;
        final String value;

        Question(String header, String text, String detail, boolean many, boolean free, List<Option> options,
                String value) {
            this.header = header;
            this.text = text;
            this.detail = detail;
            this.many = many;
            this.free = free;
            this.options = Collections.unmodifiableList(options);
            this.value = value;
        }
    }

    /** The answer to one question: places of options, and text of the user. */
    static final class Pick {
        final List<Integer> options;
        final String text;

        Pick(List<Integer> options, String text) {
            this.options = Collections.unmodifiableList(options);
            this.text = text;
        }
    }

    /** What the user decided. */
    static final class Reply {
        final char code;
        /** One for each question, for {@link #ANSWER} only. */
        final List<Pick> picks;

        Reply(char code, List<Pick> picks) {
            this.code = code;
            this.picks = Collections.unmodifiableList(picks);
        }
    }

    final String id;
    final String session;
    final char kind;
    /** The tool that waits, or the program that asks. */
    final String title;
    final String reason;
    /** The tool call in the transcript that waits, or empty. */
    final String callId;
    final List<Choice> choices;
    final List<Question> questions;
    /** The harness ends the request by itself after some time. */
    final boolean timed;
    final boolean declinable;
    /** This app can't show the request completely, so it must not answer it. */
    final boolean blocked;

    Ask(String id, String session, char kind, String title, String reason, String callId, List<Choice> choices,
            List<Question> questions, boolean timed, boolean declinable, boolean blocked) {
        this.id = id;
        this.session = session;
        this.kind = kind;
        this.title = title;
        this.reason = reason;
        this.callId = callId;
        this.choices = Collections.unmodifiableList(choices);
        this.questions = Collections.unmodifiableList(questions);
        this.timed = timed;
        this.declinable = declinable;
        this.blocked = blocked;
    }

    static Ask blocked(String id, String session, char kind) {
        return new Ask(id, session, kind, "", "", "", Collections.emptyList(), Collections.emptyList(), false, false, true);
    }

    /** What the adapter gets for an approval code, or null when this request has no such choice. */
    String choice(char code) {
        for (Choice choice : choices) if (choice.code == code) return choice.value;
        return null;
    }

    /**
     * Read what the native screen sends: the code, and for {@link #ANSWER} one line for each question with the places
     * of its options, a tab and escaped text. Null when it is not a complete answer to this request.
     */
    Reply read(String text) {
        String[] lines = text.split("\n", -1);
        if (blocked || lines[0].length() != 1) return null;
        char code = lines[0].charAt(0);
        if (code != ANSWER) {
            boolean known = code == DECLINE ? kind == QUESTIONS && declinable : kind == APPROVAL && choice(code) != null;
            return known && lines.length == 1 ? new Reply(code, Collections.emptyList()) : null;
        }
        if (kind != QUESTIONS || questions.isEmpty() || lines.length != questions.size() + 1) return null;
        List<Pick> picks = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            Pick pick = pick(questions.get(i), lines[i + 1]);
            if (pick == null) return null;
            picks.add(pick);
        }
        return new Reply(code, picks);
    }

    private static Pick pick(Question question, String line) {
        int tab = line.indexOf('\t');
        if (tab < 0) return null;
        List<Integer> places = new ArrayList<>();
        if (tab > 0) {
            for (String number : line.substring(0, tab).split(",", -1)) {
                int at;
                try {
                    at = Integer.parseInt(number);
                } catch (NumberFormatException wrong) {
                    return null;
                }
                if (at < 0 || at >= question.options.size() || places.contains(at)) return null;
                places.add(at);
            }
        }
        String text = PageText.unescape(line.substring(tab + 1)).trim();
        if (!text.isEmpty() && (!question.free || text.length() > MAX_CUSTOM)) return null;
        if (places.isEmpty() && text.isEmpty()) return null;
        if (!question.many && places.size() + (text.isEmpty() ? 0 : 1) != 1) return null;
        return new Pick(places, text);
    }
}
