package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.ProposalField;
import ug.ugainsurance.applications.infrastructure.ProposalFieldRepository;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.shared.crypto.FieldCipher;
import ug.ugainsurance.shared.web.ApiException;

/**
 * The proposal form a product's insurer defined (FR-P-01). Every material-fact question carries
 * why it is asked and that a false answer can void the cover (FR-P-03). Answers to health
 * questions never sit in the answers column: they are encrypted with the health key (SDD 5.2.3).
 */
@Service
public class ProposalForms {

    /**
     * Shown beside every material question and the declaration (FR-P-03): the client is told, before answering,
     * what a false answer can cost.
     */
    public static final String FALSE_ANSWER_WARNING = "A false answer can cancel your cover.";
    /**
     * The longest free-text answer. Answers are kept in one JSON column, so one box cannot grow it without limit.
     */
    static final int MAX_TEXT = 500;

    public record Field(String key, String label, String type, boolean required, List<String> options,
                        boolean materialFact, String whyAsked, String warning, boolean health, String help) {
    }

    public record Form(UUID productId, String title, String category, String beneficiaries, List<Field> fields) {
    }

    private final ProposalFieldRepository fields;
    private final PublishedContent content;
    private final FieldCipher cipher;
    private final ObjectMapper json;

    ProposalForms(ProposalFieldRepository fields, PublishedContent content, FieldCipher cipher, ObjectMapper json) {
        this.fields = fields;
        this.content = content;
        this.cipher = cipher;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public Form form(UUID productId) {
        PublishedContent.ProductTerms p = content.terms(productId).filter(PublishedContent.ProductTerms::active)
                .orElseThrow(() -> ApiException.notFound("product_not_found", "No such product"));
        return new Form(p.id(), p.title(), p.category(), p.beneficiaries(), fields(productId).stream().map(ProposalForms::view).toList());
    }

    List<ProposalField> fields(UUID productId) {
        return fields.findByProductIdAndActiveTrueOrderByPositionAsc(productId);
    }

    static Field view(ProposalField f) {
        boolean material = Boolean.TRUE.equals(f.getIsMaterialFact());
        return new Field(f.getFieldKey(), f.getLabel(), f.getFieldType(), Boolean.TRUE.equals(f.getRequired()),
                f.getOptions() == null ? List.of() : f.getOptions(), material, f.getWhyAsked(),
                material ? FALSE_ANSWER_WARNING : null, Boolean.TRUE.equals(f.getIsHealth()), f.getHelp());
    }

    /**
     * Checks one batch of answers against the form and returns them normalised, split into
     * ordinary answers and health answers. Photo and document fields are answered by uploads;
     * the National ID is handled by the caller.
     */
    record Checked(Map<String, Object> answers, Map<String, Object> health, String nationalId) {
    }

    Checked check(List<ProposalField> form, Map<String, Object> answers) {
        Map<String, ProposalField> byKey = new HashMap<>();
        form.forEach(f -> byKey.put(f.getFieldKey(), f));
        Map<String, Object> plain = new LinkedHashMap<>();
        Map<String, Object> health = new LinkedHashMap<>();
        String nin = null;
        for (Map.Entry<String, Object> e : answers.entrySet()) {
            ProposalField f = byKey.get(e.getKey());
            if (f == null) {
                throw ApiException.unprocessable("unknown_field", "This form has no field " + e.getKey(), e.getKey());
            }
            Object v = e.getValue();
            if (v == null || (v instanceof String s && s.isBlank())) {
                (Boolean.TRUE.equals(f.getIsHealth()) ? health : plain).put(f.getFieldKey(), null);
                continue;
            }
            Object value = switch (f.getFieldType()) {
                case "text" -> text(f, v);
                case "number" -> number(f, v);
                case "date" -> date(f, v);
                case "boolean" -> bool(f, v);
                case "select" -> select(f, v);
                case "national_id" -> {
                    nin = String.valueOf(v);
                    yield null;
                }
                default -> throw ApiException.unprocessable("upload_field", f.getLabel() + " is answered with an upload", f.getFieldKey());
            };
            if ("national_id".equals(f.getFieldType())) {
                continue;
            }
            (Boolean.TRUE.equals(f.getIsHealth()) ? health : plain).put(f.getFieldKey(), value);
        }
        return new Checked(plain, health, nin);
    }

    /** Health answers of an application, decrypted. Only for callers who checked the permission. */
    Map<String, Object> healthAnswers(Application a) {
        if (a.getHealthAnswersEnc() == null) {
            return new LinkedHashMap<>();
        }
        return json.readValue(cipher.decrypt(a.getHealthAnswersEnc()), new TypeReference<LinkedHashMap<String, Object>>() { });
    }

    void storeHealthAnswers(Application a, Map<String, Object> health) {
        Map<String, Object> merged = healthAnswers(a);
        merged.putAll(health);
        merged.values().removeIf(java.util.Objects::isNull);
        a.setHealthAnswersEnc(merged.isEmpty() ? null : cipher.encrypt(FieldCipher.Key.HEALTH, json.writeValueAsString(merged)));
    }

    private static String text(ProposalField f, Object v) {
        String s = String.valueOf(v).trim();
        if (s.length() > MAX_TEXT) {
            throw ApiException.badRequest("too_long", f.getLabel() + ": at most " + MAX_TEXT + " characters", f.getFieldKey());
        }
        return s;
    }

    private static Object number(ProposalField f, Object v) {
        try {
            double d = v instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(v).replace(",", "").trim());
            if (d < 0 || d > 1e12 || Double.isNaN(d)) {
                throw new NumberFormatException();
            }
            return d == Math.rint(d) ? (Object) (long) d : d;
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("invalid_number", f.getLabel() + ": enter a number", f.getFieldKey());
        }
    }

    private static String date(ProposalField f, Object v) {
        try {
            LocalDate d = LocalDate.parse(String.valueOf(v));
            if (d.isBefore(LocalDate.of(1900, 1, 1)) || d.isAfter(LocalDate.now().plusYears(2))) {
                throw ApiException.badRequest("invalid_date", f.getLabel() + ": check the date", f.getFieldKey());
            }
            return d.toString();
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("invalid_date", f.getLabel() + ": use a date like 1994-03-14", f.getFieldKey());
        }
    }

    private static Boolean bool(ProposalField f, Object v) {
        if (v instanceof Boolean b) {
            return b;
        }
        String s = String.valueOf(v).toLowerCase();
        if (s.equals("true") || s.equals("yes")) {
            return true;
        }
        if (s.equals("false") || s.equals("no")) {
            return false;
        }
        throw ApiException.badRequest("invalid_answer", f.getLabel() + ": answer yes or no", f.getFieldKey());
    }

    private static String select(ProposalField f, Object v) {
        String s = String.valueOf(v);
        if (f.getOptions() == null || !f.getOptions().contains(s)) {
            throw ApiException.badRequest("invalid_option", f.getLabel() + ": choose one of the options", f.getFieldKey());
        }
        return s;
    }
}
