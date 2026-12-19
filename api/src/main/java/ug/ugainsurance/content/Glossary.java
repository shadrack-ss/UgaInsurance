package ug.ugainsurance.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.content.domain.GlossaryExample;
import ug.ugainsurance.content.domain.GlossaryTerm;
import ug.ugainsurance.content.infrastructure.GlossaryExampleRepository;
import ug.ugainsurance.content.infrastructure.GlossaryTermRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * Insurance terms explained in plain words (FR-L-08). A version's content carries the entries
 * for the terms its cards use, so the phone can open them with no network (NFR-AV-02). The
 * phone marks the words; the API decides which entries a version needs.
 */
@Service
@Transactional(readOnly = true)
public class Glossary {

    /** One entry as the phone shows it (Figma: Overlay · Glossary). */
    public record Entry(String term, List<String> aliases, String definition, String alsoCalled, String example,
                        Integer cardPosition) {
    }

    private final GlossaryTermRepository terms;
    private final GlossaryExampleRepository examples;

    Glossary(GlossaryTermRepository terms, GlossaryExampleRepository examples) {
        this.terms = terms;
        this.examples = examples;
    }

    /** Every term in a language, with English for terms not translated yet (NFR-L-01). */
    public List<Entry> all(String language) {
        return merged(language).stream().map(t -> entry(t, null, null)).toList();
    }

    /** The entries for the terms that appear in these cards, with this product's examples. */
    List<Entry> forCards(String language, UUID productId, List<PublishedContent.ClientCard> cards) {
        Map<UUID, String> byTerm = examples.findByProductId(productId).stream()
                .collect(Collectors.toMap(GlossaryExample::getTermId, GlossaryExample::getExample, (a, b) -> a));
        String text = cards.stream().map(Glossary::textOf).collect(Collectors.joining("\n"));
        List<Entry> out = new ArrayList<>();
        for (GlossaryTerm t : merged(language)) {
            if (!appears(t, text)) {
                continue;
            }
            Integer position = t.getCardType() == null ? null : cards.stream()
                    .filter(c -> t.getCardType().equals(c.type())).map(PublishedContent.ClientCard::position).findFirst().orElse(null);
            out.add(entry(t, byTerm.get(t.getId()), position));
        }
        return out;
    }

    static boolean appears(GlossaryTerm t, String text) {
        List<String> forms = new ArrayList<>(t.getAliases());
        forms.add(0, t.getTerm());
        for (String f : forms) {
            if (Pattern.compile("(?<!\\p{L})" + Pattern.quote(f) + "(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private List<GlossaryTerm> merged(String language) {
        UUID insurer = InsurerContext.require();
        Map<String, GlossaryTerm> out = new LinkedHashMap<>();
        if (!PublishedContent.FALLBACK_LANGUAGE.equals(language)) {
            terms.findByInsurerIdAndLanguageAndActiveTrueOrderByTermAsc(insurer, language).forEach(t -> out.put(key(t), t));
        }
        terms.findByInsurerIdAndLanguageAndActiveTrueOrderByTermAsc(insurer, PublishedContent.FALLBACK_LANGUAGE)
                .forEach(t -> out.putIfAbsent(key(t), t));
        return new ArrayList<>(out.values());
    }

    private static String key(GlossaryTerm t) {
        return t.getCardType() != null ? "type:" + t.getCardType() + ":" + t.getTerm().toLowerCase() : t.getTerm().toLowerCase();
    }

    private static Entry entry(GlossaryTerm t, String example, Integer position) {
        return new Entry(t.getTerm(), t.getAliases(), t.getDefinition(), t.getAlsoCalled(), example, position);
    }

    private static String textOf(PublishedContent.ClientCard c) {
        StringBuilder b = new StringBuilder(c.title()).append('\n').append(c.body());
        for (Map<String, Object> p : c.points()) {
            b.append('\n').append(p.getOrDefault("label", "")).append(' ').append(p.getOrDefault("text", ""));
        }
        if (c.example() != null) {
            b.append('\n').append(c.example());
        }
        return b.toString();
    }
}
