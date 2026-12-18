package ug.ugainsurance.content;

import ug.ugainsurance.content.domain.Card;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The words a client reads on a card, used for the 60-word rule and for conflict flags. */
final class CardText {

    /** Tones a point can carry; "covered" and "not_covered" feed the conflict check. */
    static final List<String> TONES = List.of("covered", "not_covered", "waiting", "limit", "note");

    private CardText() {
    }

    /** Body, points and example; the headline is limited separately (60 characters). */
    static int words(String body, List<Map<String, Object>> points, String example) {
        int n = count(body) + count(example);
        for (Map<String, Object> p : points == null ? List.<Map<String, Object>>of() : points) {
            n += count(str(p.get("label"))) + count(str(p.get("text")));
        }
        return n;
    }

    static int words(Card c) {
        return words(c.getBody(), c.getPoints(), c.getExample());
    }

    /** Text that says something is covered: a covered card's own text plus covered points anywhere. */
    static List<String> covered(Card c) {
        return toned(c, "covered");
    }

    static List<String> notCovered(Card c) {
        return toned(c, "not_covered");
    }

    private static List<String> toned(Card c, String tone) {
        List<String> out = new ArrayList<>();
        if (tone.equals(c.getType())) {
            out.addAll(sentences(c.getBody()));
            out.addAll(sentences(c.getExample()));
        }
        for (Map<String, Object> p : c.getPoints() == null ? List.<Map<String, Object>>of() : c.getPoints()) {
            if (tone.equals(p.get("tone"))) {
                String label = str(p.get("label"));
                String text = str(p.get("text"));
                out.add(label == null || label.isBlank() ? text : text == null || text.isBlank() ? label : label + ": " + text);
            }
        }
        out.removeIf(s -> s == null || s.isBlank());
        return out;
    }

    /** Snippets of the card's text that contain the term (for the review screen). */
    static String containing(List<String> snippets, String term) {
        String key = ConflictFinder.normalise(term);
        return String.join(" · ", snippets.stream().filter(sn -> ConflictFinder.terms(sn).containsKey(key)).toList());
    }

    private static List<String> sentences(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(text.trim().split("(?<=[.!?])\\s+"));
    }

    static int count(String s) {
        return s == null || s.isBlank() ? 0 : s.trim().split("\\s+").length;
    }

    static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
