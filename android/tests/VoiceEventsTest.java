package ir.aturzone.dshremote;

import java.util.List;

/** Host-JVM tests for voice state lines, level bytes, transcript events, history rules and PromptQueue. */
final class VoiceEventsTest {
    private static int checks;

    public static void main(String[] arguments) {
        stateLines();
        textPayloads();
        levels();
        transcriptEvents();
        fileWords();
        history();
        promptQueue();
        System.out.println(checks + " checks passed");
    }

    private static void stateLines() {
        VoiceEvents.State state = new VoiceEvents.State();
        state.phase = VoiceEvents.PHASE_LISTENING;
        state.lang = "en";
        state.loaded = true;
        state.consent = true;
        state.library = false;
        state.packFa = VoiceEvents.PACK_READY;
        state.packEn = VoiceEvents.PACK_PARTIAL;
        state.vad = true;
        state.guard = false;
        state.op = VoiceEvents.OP_DOWNLOAD;
        state.pack = "fa";
        state.progress = 42;
        state.notice = VoiceEvents.NOTICE_NO_SOUND;
        state.delivered = VoiceEvents.DELIVERED_CLIPBOARD;
        state.history = 7;
        String line = state.format();
        yes(line.startsWith("V1\t"));
        equal(15, count(line, '\t'));
        VoiceEvents.State parsed = VoiceEvents.State.parse(line);
        yes(parsed != null);
        equal(VoiceEvents.PHASE_LISTENING, parsed.phase);
        equal("en", parsed.lang);
        yes(parsed.loaded && parsed.consent && !parsed.library);
        equal(VoiceEvents.PACK_READY, parsed.packFa);
        equal(VoiceEvents.PACK_PARTIAL, parsed.packEn);
        yes(parsed.vad && !parsed.guard);
        equal(VoiceEvents.OP_DOWNLOAD, parsed.op);
        equal("fa", parsed.pack);
        equal(42, parsed.progress);
        equal(VoiceEvents.NOTICE_NO_SOUND, parsed.notice);
        equal(VoiceEvents.DELIVERED_CLIPBOARD, parsed.delivered);
        equal(7, parsed.history);

        VoiceEvents.State dirty = new VoiceEvents.State();
        dirty.notice = "bad\tline\nwith=eq";
        dirty.progress = -1;
        dirty.pack = "";
        String dirtyLine = dirty.format();
        equal(15, count(dirtyLine, '\t'));
        VoiceEvents.State clean = VoiceEvents.State.parse(dirtyLine);
        equal("bad_line_with_eq", clean.notice);
        equal(-1, clean.progress);
        equal("", clean.pack);

        no(VoiceEvents.State.parse(null) != null);
        no(VoiceEvents.State.parse("") != null);
        no(VoiceEvents.State.parse("V2\tstate=idle") != null);
        VoiceEvents.State partial = VoiceEvents.State.parse("V1\tstate=weird\tprogress=x\thist=-4\tunknown=1\tpack=");
        yes(partial != null);
        equal("weird", partial.phase);
        equal(-1, partial.progress);
        equal(0, partial.history);
        equal("", partial.pack);
        yes(partial.library);
    }

    private static void textPayloads() {
        String partial = VoiceEvents.formatText(false, "سلام دنیا");
        equal("partial\nسلام دنیا", partial);
        VoiceEvents.Text parsed = VoiceEvents.parseText(partial);
        no(parsed.finalText);
        equal("سلام دنیا", parsed.text);
        String finalPayload = VoiceEvents.formatText(true, "می‌شود\nخط دوم");
        equal("final\nمی‌شود\nخط دوم", finalPayload);
        VoiceEvents.Text parsedFinal = VoiceEvents.parseText(finalPayload);
        yes(parsedFinal.finalText);
        equal("می‌شود\nخط دوم", parsedFinal.text);
        equal("", VoiceEvents.parseText("final\n").text);
        no(VoiceEvents.parseText(null) != null);
        no(VoiceEvents.parseText("final") != null);
        no(VoiceEvents.parseText("other\ntext") != null);
    }

    private static void levels() {
        int[] bars = new int[40];
        for (int i = 0; i < bars.length; i++) bars[i] = i * 10 - 5;
        byte[] formatted = VoiceEvents.formatLevels(bars);
        equal(32, formatted.length);
        equal((byte) 0, formatted[0]);
        equal((byte) 5, formatted[1]);
        equal((byte) 255, formatted[27]);
        equal((byte) 255, formatted[31]);
        equal(32, VoiceEvents.formatLevels(null).length);
        float[] floats = new float[] {-1f, Float.NaN, 0f, 0.5f, 1f, 2f, 0.25f};
        byte[] scaled = VoiceEvents.levelsFromFloats(floats);
        equal(32, scaled.length);
        equal((byte) 0, scaled[0]);
        equal((byte) 0, scaled[1]);
        equal((byte) 0, scaled[2]);
        equal((byte) 128, scaled[3]);
        equal((byte) 255, scaled[4]);
        equal((byte) 255, scaled[5]);
        equal((byte) 64, scaled[6]);
        equal((byte) 0, scaled[7]);
        byte[] copy = VoiceEvents.copyLevels(scaled);
        equal(32, copy.length);
        scalar(scaled[3], copy[3]);
        copy[3] = 1;
        scalar((byte) 128, scaled[3]);
        rejects(() -> VoiceEvents.copyLevels(new byte[31]));
        rejects(() -> VoiceEvents.copyLevels(null));
    }

    private static void transcriptEvents() {
        VoiceEvents.Transcript transcript = new VoiceEvents.Transcript();
        yes(transcript.consume("[{\"type\":\"commit\",\"words\":[{\"text\":\"Hello,\",\"start\":0.5,\"end\":0.9}]}]"));
        equal("Hello,", transcript.committed());
        equal("Hello,", transcript.preview());
        yes(transcript.consume("[{\"type\":\"commit\",\"words\":[{\"text\":\"می\",\"start\":0,\"end\":0.1},"
                + "{\"text\":\"‌شود\",\"start\":0.1,\"end\":0.2,\"join\":true},"
                + "{\"text\":\"گفت\",\"start\":0.2,\"end\":0.3}]}]"));
        equal("Hello, می‌شود گفت", transcript.committed());

        yes(transcript.consume("[{\"type\":\"partial\",\"open\":[{\"text\":\"Mr.\",\"start\":0,\"end\":0.1}],"
                + "\"tail\":[{\"text\":\"Quil\",\"start\":0.1,\"end\":0.2}]}]"));
        equal("Hello, می‌شود گفت Mr. Quil", transcript.preview());
        yes(transcript.consume("[{\"type\":\"commit\",\"words\":[{\"text\":\"Quilter\",\"start\":0.2,\"end\":0.8}]}]"));
        equal("Hello, می‌شود گفت Quilter", transcript.preview());
        no(transcript.hasPartial());

        yes(transcript.consume("[{\"type\":\"replace\",\"words\":[{\"text\":\"Fresh\",\"start\":0,\"end\":0.1},"
                + "{\"text\":\"start\",\"start\":0.1,\"end\":0.2}]}]"));
        equal("Fresh start", transcript.committed());
        yes(transcript.consume("[{\"type\":\"eou\",\"at\":1.0,\"p\":0.7},{\"type\":\"partial\",\"open\":[],\"tail\":[]}]"));
        equal("Fresh start", transcript.preview());
        equal("Fresh start", transcript.finishText());

        transcript.reset();
        yes(transcript.consume("[{\"type\":\"commit\",\"words\":[{\"text\":\"line1\",\"start\":0,\"end\":0.1},"
                + "{\"text\":\"\\n\\n\",\"join\":true,\"start\":0.1,\"end\":0.1},"
                + "{\"text\":\"line2\",\"start\":0.1,\"end\":0.2}]}]"));
        equal("line1\n\nline2", transcript.committed());
        equal("line1\n\nline2", transcript.finishText());

        VoiceEvents.Transcript unicode = new VoiceEvents.Transcript();
        yes(unicode.consume("[{\"type\":\"commit\",\"words\":[{\"text\":\"\\u0627\\u0646\\u0639\\u06a9\\u0627\\u0633\"}]}]"));
        equal("انعکاس", unicode.committed());
        equal("انعکاس", unicode.finishText());

        VoiceEvents.Transcript bad = new VoiceEvents.Transcript();
        yes(bad.consume("[{\"type\":\"commit\",\"words\":[{\"text\":\"keep\"}]}]"));
        no(bad.consume("{not json"));
        no(bad.consume("[{\"type\":\"commit\",\"words\":["));
        equal("keep", bad.committed());
        yes(bad.consume(""));
        yes(bad.consume("[]"));
    }

    private static void fileWords() {
        VoiceEvents.Transcript transcript = new VoiceEvents.Transcript();
        yes(transcript.consumeFileWords("[{\"text\":\"Mr.\",\"start\":0.48,\"end\":0.52},"
                + "{\"text\":\"Quilter\",\"start\":0.8,\"end\":1.12}]"));
        yes(transcript.consumeFileWords("[{\"text\":\"is\",\"start\":1.36,\"end\":1.52}]"));
        equal("Mr. Quilter is", transcript.committed());
        yes(transcript.consumeFileWords("[{\"text\":\"سطر\",\"start\":1,\"end\":2},"
                + "{\"text\":\"\\n\",\"join\":true,\"start\":2,\"end\":2},"
                + "{\"text\":\"دوم\",\"start\":2,\"end\":3}]"));
        equal("Mr. Quilter is سطر\nدوم", transcript.finishText());
        VoiceEvents.Transcript bad = new VoiceEvents.Transcript();
        no(bad.consumeFileWords("[{\"text\":\"ok\"},]"));
    }

    private static void history() {
        VoiceEvents.History history = new VoiceEvents.History();
        for (int i = 1; i <= 55; i++) {
            VoiceEvents.HistoryEntry entry = history.record(1000L + i, 3L, "s-1", i % 2 == 0 ? "en" : "fa",
                    "fa.tzf", 2500L, "متن\t" + i + "\nline\\end", i % 3 == 0 ? "clipboard" : "invalid");
            equal((long) i, entry.id);
            equal(i % 3 == 0 ? VoiceEvents.DELIVERED_CLIPBOARD : VoiceEvents.DELIVERED_NONE, entry.delivered);
        }
        equal(50, history.size());
        equal(55L, history.entries().get(0).id);
        equal(6L, history.entries().get(49).id);
        no(history.find(1L) != null);
        yes(history.find(55L) != null);
        history.updateDelivered(55L, VoiceEvents.DELIVERED_INSERTED);
        equal(VoiceEvents.DELIVERED_INSERTED, history.find(55L).delivered);
        String encoded = history.encode();
        yes(encoded.contains("\\t"));
        yes(encoded.contains("\\n"));
        yes(encoded.contains("\\\\end"));
        VoiceEvents.History decoded = VoiceEvents.History.decode(encoded);
        equal(50, decoded.size());
        equal("متن\t55\nline\\end", decoded.find(55L).text);
        equal(VoiceEvents.DELIVERED_INSERTED, decoded.find(55L).delivered);
        VoiceEvents.HistoryEntry next = decoded.record(2000L, 0L, "", "fa", "fa.tzf", 1000L, "next", "none");
        equal(56L, next.id);
        equal(50, decoded.size());
        equal(7L, decoded.entries().get(49).id);

        VoiceEvents.History damaged = VoiceEvents.History.decode("bad\n"
                + "1\t2\t3\t\ts\tm\t10\tinserted\tfirst\n"
                + "1\t2\t3\t\ts\tm\t10\tinserted\tduplicate\n"
                + "2\tnot-a-number\t3\t\ts\tm\t10\tnone\tbad\n");
        equal(1, damaged.size());
        equal("first", damaged.find(1L).text);
        damaged.clear();
        equal(0, damaged.size());
        equal(0, VoiceEvents.History.decode("").size());
        equal(0, VoiceEvents.History.decode(null).size());
    }

    private static void promptQueue() {
        PromptQueue<String> queue = new PromptQueue<>();
        yes(queue.add("page-1"));
        no(queue.add("voice-1"));
        no(queue.add("page-2"));
        equal(3, queue.waitingCount());
        yes(queue.isOpen());
        List<String> pages = queue.drainIf(value -> value.startsWith("page"));
        equal(2, pages.size());
        equal("page-1", pages.get(0));
        equal("page-2", pages.get(1));
        yes(queue.isOpen());
        equal(1, queue.waitingCount());
        equal(List.of("voice-1"), queue.close());
        no(queue.isOpen());
        equal(0, queue.waitingCount());
    }

    private static int count(String text, char target) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == target) count++;
        return count;
    }

    private static void rejects(Runnable action) {
        try {
            action.run();
            throw new AssertionError("expected rejection");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void equal(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
        checks++;
    }

    private static void scalar(int expected, int actual) {
        if (expected != actual) throw new AssertionError("expected " + expected + " but got " + actual);
        checks++;
    }

    private static void yes(boolean value) {
        equal(true, value);
    }

    private static void no(boolean value) {
        equal(false, value);
    }
}
