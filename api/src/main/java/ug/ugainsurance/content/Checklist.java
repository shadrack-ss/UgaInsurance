package ug.ugainsurance.content;

import ug.ugainsurance.content.domain.Card;
import ug.ugainsurance.content.domain.Check;
import ug.ugainsurance.content.domain.ContentFlag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What a version must have before it is submitted and published (Figma 15, right column).
 * Submitting needs every item except "flags resolved"; publishing needs them all.
 */
final class Checklist {

    record Item(String key, String label, boolean ok, String detail) {
    }

    /** The key-fact topics every product covers (SRS FR-L-02). */
    static final Map<String, String> KEY_FACT_TYPES = Map.of(
            "covered", "what is covered", "not_covered", "what is not covered", "limit", "the most it pays",
            "waiting_period", "waiting periods", "excess", "how the excess is set", "how_to_claim", "how and when to claim");

    private static final Set<String> NEED_CLAUSE = Set.of("covered", "not_covered", "limit", "waiting_period", "excess");
    static final String FLAGS = "flags_resolved";

    private Checklist() {
    }

    static List<Item> evaluate(List<Card> cards, Map<UUID, Check> checks, List<ContentFlag> flags, boolean flagsComputed) {
        List<Item> items = new ArrayList<>();
        List<String> long_ = cards.stream().filter(c -> CardText.words(c) > 60).map(c -> "card " + c.getPosition()).toList();
        items.add(new Item("words", "Every card has 60 words or fewer", long_.isEmpty(),
                long_.isEmpty() ? null : "Too long: " + String.join(", ", long_)));

        Set<String> present = cards.stream().filter(Card::getIsKeyFact).map(Card::getType).collect(Collectors.toSet());
        List<String> missing = KEY_FACT_TYPES.entrySet().stream().filter(e -> !present.contains(e.getKey()))
                .map(Map.Entry::getValue).sorted().toList();
        items.add(new Item("key_facts", "Key facts cover what is covered, not covered, limits, waiting periods, excess and claiming",
                missing.isEmpty(), missing.isEmpty() ? null : "Missing: " + String.join(", ", missing)));

        List<String> noClause = cards.stream().filter(c -> NEED_CLAUSE.contains(c.getType()))
                .filter(c -> c.getClauseRef() == null || c.getClauseRef().isBlank()).map(c -> "card " + c.getPosition()).toList();
        items.add(new Item("clauses", "Each key-fact card names its policy clauses", noClause.isEmpty(),
                noClause.isEmpty() ? null : "No clause: " + String.join(", ", noClause)));

        long critical = cards.stream().filter(Card::getCritical).count();
        List<String> unchecked = cards.stream().filter(Card::getCritical).filter(c -> !checks.containsKey(c.getId()))
                .map(c -> "card " + c.getPosition()).toList();
        boolean enoughChecks = checks.size() >= 3 && unchecked.isEmpty();
        items.add(new Item("checks", "3 comprehension checks on critical cards", enoughChecks,
                enoughChecks ? null : !unchecked.isEmpty() ? "No check on " + String.join(", ", unchecked)
                        : checks.size() + " of 3 checks (" + critical + " critical cards)"));

        boolean rights = cards.stream().anyMatch(c -> "rights".equals(c.getType())
                && mentions(c, "IRA") && mentions(c, "Tribunal"));
        items.add(new Item("rights", "Rights card names the IRA and the Insurance Appeals Tribunal", rights,
                rights ? null : "Add a rights card that names both (FR-L-07)"));

        long open = flags.stream().filter(f -> "open".equals(f.getStatus())).count();
        items.add(new Item(FLAGS, "All conflict flags resolved", flagsComputed && open == 0,
                !flagsComputed ? "Checked when the version is submitted" : open == 0 ? null : open + " still open"));
        return items;
    }

    private static boolean mentions(Card c, String word) {
        String all = String.join(" ", c.getTitle(), c.getBody() == null ? "" : c.getBody(),
                c.getExample() == null ? "" : c.getExample(),
                c.getPoints() == null ? "" : c.getPoints().toString());
        return all.contains(word);
    }
}
