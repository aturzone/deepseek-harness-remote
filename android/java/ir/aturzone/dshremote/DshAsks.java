package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the DSH requests {@code approval/request} and {@code user-questions/request} into an {@link Ask}, and the
 * reply of the user into the outcome that {@code $events/result} takes. Pure Java.
 */
final class DshAsks {
    static final String APPROVAL = "approval/request";
    static final String QUESTIONS = "user-questions/request";
    private static final int MAX_ID = 200;
    private static final Pattern ADVISED = Pattern.compile("\\s*(?:\\((?:recommended|推荐)\\)|（(?:recommended|推荐)）)\\s*$",
            Pattern.CASE_INSENSITIVE);

    private DshAsks() {}

    /** The request of a waterfall frame. Null for one that no user can answer, such as an event of a newer DSH. */
    static Ask ask(Map<?, ?> frame) {
        String id = Json.string(frame.get("eventId"));
        String session = Json.string(frame.get("agentId"));
        String event = Json.string(frame.get("event"));
        if (id == null || id.isEmpty() || id.length() > MAX_ID || !SessionMerge.validId(session)) return null;
        for (int i = 0; i < id.length(); i++) if (id.charAt(i) <= ' ' || id.charAt(i) == 0x7F) return null;
        Map<?, ?> request = Json.map(frame.get("request"));
        if (APPROVAL.equals(event)) return approval(id, session, request);
        if (QUESTIONS.equals(event)) return questions(id, session, request);
        return null;
    }

    private static Ask approval(String id, String session, Map<?, ?> request) {
        String tool = request == null ? null : Json.string(request.get("toolName"));
        if (tool == null || tool.isEmpty()) return Ask.blocked(id, session, Ask.APPROVAL);
        String reason = english(request.get("displayReason"));
        if (reason.isEmpty()) reason = text(request.get("reason"));
        return new Ask(id, session, Ask.APPROVAL, shown(tool, Ask.MAX_TITLE), shown(reason, Ask.MAX_TEXT),
                text(request.get("callId")),
                Arrays.asList(new Ask.Choice(Ask.ALLOW, "allowed-once"), new Ask.Choice(Ask.DENY, "rejected")),
                Collections.emptyList(), false, false, false);
    }

    private static Ask questions(String id, String session, Map<?, ?> request) {
        List<?> items = request == null ? null : Json.list(request.get("questions"));
        Ask blocked = Ask.blocked(id, session, Ask.QUESTIONS);
        if (items == null || items.isEmpty() || items.size() > Ask.MAX_QUESTIONS) return blocked;
        List<Ask.Question> questions = new ArrayList<>();
        for (Object item : items) {
            Ask.Question question = question(Json.map(item));
            if (question == null) return blocked;
            questions.add(question);
        }
        Map<?, ?> wait = Json.map(request.get("wait"));
        boolean timed = request.get("timeout") != null || (wait != null && Boolean.TRUE.equals(wait.get("timed")));
        Map<?, ?> first = Json.map(items.get(0));
        Map<?, ?> intent = Json.map(first.get("intent"));
        if (items.size() == 1 && intent != null && "approval".equals(intent.get("kind"))) {
            Ask decision = decision(id, session, first, intent, questions, timed);
            if (decision != null) return decision;
        }
        String callId = wait == null ? null : Json.string(wait.get("callId"));
        String plan = intent == null ? "" : text(intent.get("callId"));
        // A question that a tool call waits for ends with that call. Only a plain one can go back without an answer.
        return new Ask(id, session, Ask.QUESTIONS, "", "", callId == null ? plan : callId, Collections.emptyList(),
                questions, timed, callId == null, false);
    }

    /** A permission that a program asks for as a question with fixed answers. Null when an answer is not offered. */
    private static Ask decision(String id, String session, Map<?, ?> item, Map<?, ?> intent,
            List<Ask.Question> questions, boolean timed) {
        Set<String> offered = new HashSet<>();
        for (Ask.Option option : questions.get(0).options) offered.add(option.value);
        String approve = Json.string(intent.get("approve"));
        String reject = Json.string(intent.get("reject"));
        if (!offered.contains(approve) || !offered.contains(reject) || approve.equals(reject)) return null;
        List<Ask.Choice> choices = new ArrayList<>();
        choices.add(new Ask.Choice(Ask.ALLOW, approve));
        choices.add(new Ask.Choice(Ask.DENY, reject));
        Map<?, ?> remember = Json.map(intent.get("remember"));
        if (remember != null) {
            String always = Json.string(remember.get("approve"));
            String never = Json.string(remember.get("reject"));
            if (!offered.contains(always) || !offered.contains(never)) return null;
            choices.add(new Ask.Choice(Ask.ALWAYS, always));
            choices.add(new Ask.Choice(Ask.NEVER, never));
        }
        Map<?, ?> display = Json.map(intent.get("display"));
        String question = display == null ? "" : english(display.get("question"));
        String detail = display == null ? "" : english(display.get("detail"));
        if (question.isEmpty()) question = text(item.get("question"));
        if (detail.isEmpty()) detail = text(item.get("detail"));
        Map<?, ?> subject = Json.map(intent.get("subject"));
        String title = subject == null ? "" : text(subject.get("name"));
        return new Ask(id, session, Ask.APPROVAL, shown(title, Ask.MAX_TITLE),
                shown(detail.isEmpty() ? question : question + "\n" + detail, Ask.MAX_TEXT), "", choices, questions,
                timed, false, false);
    }

    private static Ask.Question question(Map<?, ?> item) {
        if (item == null) return null;
        String id = Json.string(item.get("id"));
        String text = Json.string(item.get("question"));
        List<?> listed = item.get("options") == null ? Collections.emptyList() : Json.list(item.get("options"));
        if (id == null || text == null || listed == null || listed.size() > Ask.MAX_OPTIONS) return null;
        Set<String> labels = new HashSet<>();
        for (Object raw : listed) {
            Map<?, ?> option = Json.map(raw);
            String label = option == null ? null : Json.string(option.get("label"));
            if (label == null || label.trim().isEmpty() || label.length() > Ask.MAX_LABEL || !labels.add(label)) return null;
        }
        // The labels of an intent are its answers as they are.
        boolean plain = Json.map(item.get("intent")) == null;
        List<Ask.Option> options = new ArrayList<>();
        for (Object raw : listed) {
            Map<?, ?> option = Json.map(raw);
            String label = Json.string(option.get("label"));
            Matcher mark = ADVISED.matcher(label);
            boolean advised = plain && mark.find() && mark.start() > 0;
            String bare = advised ? label.substring(0, mark.start()) : label;
            String value = advised && !labels.contains(bare) ? bare : label;
            options.add(new Ask.Option(shown(bare, Ask.MAX_LABEL), shown(text(option.get("description")), Ask.MAX_TEXT / 4),
                    advised, value));
        }
        return new Ask.Question(shown(text(item.get("header")), Ask.MAX_TITLE), shown(text, Ask.MAX_TEXT),
                shown(text(item.get("detail")), Ask.MAX_DETAIL), Boolean.TRUE.equals(item.get("multiSelect")), true,
                options, id);
    }

    /** The outcome for {@code $events/result}. It is never "next", which would hand the request to nobody. */
    static Map<String, Object> outcome(Ask ask, Ask.Reply reply) {
        if (reply.code == Ask.DECLINE) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("name", "UserQuestionError");
            error.put("code", "ASK_CANCELLED");
            error.put("message", "the user cancelled ask_user_question");
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("kind", "rejected");
            out.put("error", error);
            return out;
        }
        if (reply.code != Ask.ANSWER) {
            String value = ask.choice(reply.code);
            if (value == null) throw new IllegalArgumentException("No such choice");
            if (ask.questions.isEmpty()) return result(value);
            return result(answers(Collections.singletonList(answer(ask.questions.get(0), Collections.singletonList(value), ""))));
        }
        List<Object> answers = new ArrayList<>();
        for (int i = 0; i < reply.picks.size(); i++) {
            Ask.Question question = ask.questions.get(i);
            List<Object> selected = new ArrayList<>();
            for (int at : reply.picks.get(i).options) selected.add(question.options.get(at).value);
            answers.add(answer(question, selected, reply.picks.get(i).text));
        }
        return result(answers(answers));
    }

    private static Map<String, Object> result(Object value) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "result");
        out.put("value", value);
        return out;
    }

    private static Map<String, Object> answers(List<?> answers) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("answers", answers);
        return out;
    }

    private static Map<String, Object> answer(Ask.Question question, List<?> selected, String custom) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", question.value);
        out.put("selected", selected);
        if (!custom.isEmpty()) out.put("custom", custom);
        return out;
    }

    private static String text(Object value) { return value instanceof String ? (String) value : ""; }

    private static String english(Object localized) {
        Map<?, ?> map = Json.map(localized);
        return map == null ? "" : text(map.get("en"));
    }

    private static String shown(String text, int limit) { return ChatDecode.cut(PageText.visible(text.trim()), limit); }
}
