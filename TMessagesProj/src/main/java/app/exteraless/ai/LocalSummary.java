package app.exteraless.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Summary made of the message's own main sentences. */
public final class LocalSummary {

    private static final int MIN_SENTENCE = 25;
    private static final int MAX_SENTENCE = 240;
    private static final int STEM = 5;

    private static final Pattern BREAK = Pattern.compile("(?<=[.!?\u2026\u061F])\\s+|(?<=[\u3002\uFF01\uFF1F])|\\n+");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern NUMBER = Pattern.compile("\\p{N}+");
    private static final Pattern KEY = Pattern.compile(
            "важно|главн|итог|нужн|прошу|important|please|main |must|need");
    private static final Pattern COURTESY = Pattern.compile(
            "^(?:.{0,12}\\s)?(?:привет|здравств|доброе |добрый |спасибо|hello|hi |hi,|thanks|thank you|good morning)");

    private LocalSummary() {
    }

    public static String summarize(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "";
        }
        final List<String> sentences = split(text);
        final List<Set<String>> stems = new ArrayList<>();
        final Map<String, Integer> frequency = new HashMap<>();
        for (String sentence : sentences) {
            Set<String> own = stems(sentence);
            stems.add(own);
            for (String stem : own) {
                Integer count = frequency.get(stem);
                frequency.put(stem, count == null ? 1 : count + 1);
            }
        }

        final double[] scores = new double[sentences.size()];
        final List<Integer> order = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            scores[i] = score(sentences.get(i), stems.get(i), frequency, i == 0);
            order.add(i);
        }
        Collections.sort(order, (a, b) -> Double.compare(scores[b], scores[a]));
        final List<Integer> picked = new ArrayList<>(order.subList(0, Math.min(order.size(), order.size() < 10 ? 2 : 3)));
        Collections.sort(picked);

        final StringBuilder out = new StringBuilder();
        for (int index : picked) {
            if (out.length() > 0) {
                out.append(".!?\u2026:;\u061F".indexOf(out.charAt(out.length() - 1)) >= 0 ? ' ' : '\n');
            }
            out.append(cut(sentences.get(index)));
        }
        return out.toString();
    }

    private static double score(String sentence, Set<String> stems, Map<String, Integer> frequency, boolean first) {
        final String lower = sentence.toLowerCase(Locale.ROOT);
        double score = 0;
        for (String stem : stems) {
            score += frequency.get(stem) - 1;
        }
        score /= Math.sqrt(stems.size() + 1);
        int numbers = 0;
        for (Matcher m = NUMBER.matcher(sentence); numbers < 3 && m.find(); ) {
            numbers++;
        }
        score += 0.8 * Math.sqrt(numbers);
        if (first) {
            score += 1;
        }
        if (KEY.matcher(lower).find()) {
            score += 1.5;
        }
        if (COURTESY.matcher(lower).find()) {
            score -= 2;
        }
        return score;
    }

    // Short pieces such as "Hi!" or a list title join the next sentence.
    private static List<String> split(String text) {
        final List<String> out = new ArrayList<>();
        String pending = "";
        for (String part : BREAK.split(text.trim())) {
            part = part.trim();
            if (part.isEmpty()) {
                continue;
            }
            pending = pending.isEmpty() ? part : pending + ' ' + part;
            if (pending.length() >= MIN_SENTENCE) {
                out.add(pending);
                pending = "";
            }
        }
        if (!pending.isEmpty()) {
            out.add(pending);
        }
        return out;
    }

    private static Set<String> stems(String sentence) {
        final Set<String> out = new HashSet<>();
        for (Matcher m = WORD.matcher(sentence.toLowerCase(Locale.ROOT)); m.find(); ) {
            String word = m.group();
            if (word.length() > 3) {
                out.add(word.substring(0, Math.min(STEM, word.length())));
            }
        }
        return out;
    }

    private static String cut(String sentence) {
        if (sentence.length() <= MAX_SENTENCE) {
            return sentence;
        }
        int end = sentence.lastIndexOf(' ', MAX_SENTENCE);
        if (end < MAX_SENTENCE / 2) {
            end = Character.isHighSurrogate(sentence.charAt(MAX_SENTENCE - 1)) ? MAX_SENTENCE - 1 : MAX_SENTENCE;
        }
        return sentence.substring(0, end) + "\u2026";
    }
}
