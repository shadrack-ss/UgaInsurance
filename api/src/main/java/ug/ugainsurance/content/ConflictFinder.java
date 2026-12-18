package ug.ugainsurance.content;

import ug.ugainsurance.content.domain.Card;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds terms that a version says are both covered and not covered (SRS FR-S-08), e.g.
 * "chemotherapy" in a "What is covered" card and in a "What is not covered" card. A term is a
 * word of five or more letters that is not a common word; plurals count as the same term.
 * The compliance officer resolves each one, so a few false alarms are acceptable; a missed
 * contradiction is not.
 */
final class ConflictFinder {

    record Conflict(String term, Card covered, Card notCovered) {
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}][\\p{L}'’-]*");
    private static final Set<String> COMMON = Set.of(
            "about", "above", "after", "again", "against", "along", "although", "among", "annual", "another",
            "before", "being", "below", "benefit", "between", "claim", "claims", "could", "cover", "covered",
            "covers", "during", "every", "except", "excluded", "first", "following", "including", "insured",
            "insurer", "limit", "limits", "means", "might", "month", "months", "never", "other", "people",
            "person", "policy", "should", "since", "their", "there", "these", "thing", "those", "through",
            "under", "unless", "until", "where", "which", "while", "within", "without", "would", "years",
            "yourself", "always", "pays", "maximum", "amount", "excess", "costs", "paid", "start", "starts");

    private ConflictFinder() {
    }

    static List<Conflict> find(List<Card> cards) {
        Map<String, Card> covered = new LinkedHashMap<>();
        Map<String, String> display = new LinkedHashMap<>();
        for (Card c : cards) {
            for (String text : CardText.covered(c)) {
                terms(text).forEach((term, shown) -> {
                    covered.putIfAbsent(term, c);
                    display.putIfAbsent(term, shown);
                });
            }
        }
        Map<String, Conflict> found = new LinkedHashMap<>();
        for (Card c : cards) {
            for (String text : CardText.notCovered(c)) {
                for (String term : terms(text).keySet()) {
                    Card cov = covered.get(term);
                    if (cov != null && !found.containsKey(term)) {
                        found.put(term, new Conflict(display.get(term), cov, c));
                    }
                }
            }
        }
        return List.copyOf(found.values());
    }

    /** normalised term -> the word as written (first time seen). */
    static Map<String, String> terms(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = WORD.matcher(text == null ? "" : text);
        while (m.find()) {
            String word = m.group().replaceAll("['’]s$", "");
            String norm = normalise(word);
            if (norm.length() >= 5 && !COMMON.contains(norm) && !COMMON.contains(word.toLowerCase(Locale.ROOT))) {
                out.putIfAbsent(norm, word.toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    static String normalise(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.endsWith("ies") && w.length() > 5) {
            return w.substring(0, w.length() - 3) + "y";
        }
        if (w.endsWith("s") && !w.endsWith("ss") && w.length() > 5) {
            return w.substring(0, w.length() - 1);
        }
        return w;
    }
}
