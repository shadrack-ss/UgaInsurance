package ug.ugainsurance.learn;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.content.PublishedContent.ClientCard;
import ug.ugainsurance.content.PublishedContent.VersionContent;
import ug.ugainsurance.learn.domain.ReadingProgress;
import ug.ugainsurance.learn.infrastructure.ReadingProgressRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * A signed-in client's reading of one content version (FR-L-03 to FR-L-05, SDD 3.5):
 * <pre>
 * Read       = key-fact cards viewed / key-fact cards in the version (optional cards don't count)
 * Understood = checks answered correctly, x of y; a right answer on a redo counts
 * Resume     = the last card viewed
 * </pre>
 * Someone reading without an account keeps the same record on the phone; it is sent here after
 * they sign up or log in, in the same shape.
 */
@Service
@Transactional
public class Reading {

    public static final int MAX_CARDS_PER_SAVE = 200;

    public record Answer(UUID checkId, Integer option) {
    }

    /** Cards viewed in the order they were viewed, the card to resume at, and the answers. */
    public record Save(List<UUID> viewed, UUID lastCardId, List<Answer> answers) {
    }

    public record Progress(UUID versionId, int keyFactCards, int keyFactsRead, int readPercent, int checks,
                           int understood, UUID resumeCardId, Integer resumePosition, List<UUID> viewedCardIds,
                           Map<UUID, Boolean> firstAnswers, boolean finished) {
    }

    public record AnswerResult(UUID checkId, boolean correct, int correctIndex, String explanation, boolean firstTry) {
    }

    private final PublishedContent content;
    private final ReadingProgressRepository progress;

    private final JdbcTemplate jdbc;

    Reading(PublishedContent content, ReadingProgressRepository progress, JdbcTemplate jdbc) {
        this.content = content;
        this.progress = progress;
        this.jdbc = jdbc;
    }

    /** Records cards viewed and first answers; returns the scores (PUT /reading/{versionId}). */
    public Progress save(UUID clientId, UUID versionId, Save save) {
        VersionContent version = version(versionId);
        Map<UUID, ClientCard> cards = byId(version);
        List<UUID> viewed = save.viewed() == null ? List.of() : save.viewed();
        if (viewed.size() > MAX_CARDS_PER_SAVE) {
            throw ApiException.badRequest("too_many_cards", "Send at most " + MAX_CARDS_PER_SAVE + " cards at a time", "viewed");
        }
        Set<UUID> ordered = new LinkedHashSet<>(viewed);
        if (save.lastCardId() != null) {
            ordered.remove(save.lastCardId());
            ordered.add(save.lastCardId());   // the resume card is always the newest
        }
        for (UUID id : ordered) {
            if (!cards.containsKey(id)) {
                throw ApiException.unprocessable("unknown_card", "A card is not part of this version", "viewed");
            }
        }
        lock(clientId);
        Map<UUID, ReadingProgress> rows = rows(clientId, cards.keySet());
        // Rows of one save are stamped a millisecond apart in viewing order, so the last card
        // viewed is the newest and becomes the resume point.
        OffsetDateTime now = OffsetDateTime.now();
        int i = ordered.size();
        for (UUID id : ordered) {
            OffsetDateTime at = now.minusNanos(1_000_000L * --i);
            ReadingProgress row = rows.computeIfAbsent(id, cardId -> newRow(clientId, cardId, at));
            row.setViewed(true);
            if (row.getLastSeenAt().isBefore(at)) {
                row.setLastSeenAt(at);
            }
            progress.save(row);
        }
        for (Answer a : save.answers() == null ? List.<Answer>of() : save.answers()) {
            record(clientId, version, cards, rows, a.checkId(), a.option());
        }
        return progressOf(version, rows);
    }

    /** Marks an answer and explains a wrong one (FR-L-05). Records it only for a signed-in client. */
    public AnswerResult answer(Optional<UUID> clientId, UUID versionId, UUID checkId, Integer option) {
        VersionContent version = version(versionId);
        Map<UUID, ClientCard> cards = byId(version);
        ClientCard card = cardOfCheck(version, checkId);
        validOption(card, option);
        boolean first = false;
        if (clientId.isPresent()) {
            lock(clientId.get());
            Map<UUID, ReadingProgress> rows = rows(clientId.get(), cards.keySet());
            first = record(clientId.get(), version, cards, rows, checkId, option);
        }
        PublishedContent.ClientCheck check = card.check();
        return new AnswerResult(checkId, option == check.correctIndex(), check.correctIndex(), check.explanation(), first);
    }

    @Transactional(readOnly = true)
    public Progress progress(UUID clientId, UUID versionId) {
        VersionContent version = version(versionId);
        return progressOf(version, rows(clientId, byId(version).keySet()));
    }

    @Transactional(readOnly = true)
    public List<Progress> progress(UUID clientId, List<UUID> versionIds) {
        if (versionIds.size() > 50) {
            throw ApiException.badRequest("too_many_versions", "Ask for at most 50 versions at a time", "versionIds");
        }
        List<Progress> out = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(versionIds)) {
            content.readableVersion(id).ifPresent(v -> out.add(progressOf(v, rows(clientId, byId(v).keySet()))));
        }
        return out;
    }

    /** Scores from the rows (SDD 3.5). Read counts key-fact cards only (FR-L-04). */
    static Progress progressOf(VersionContent version, Map<UUID, ReadingProgress> rows) {
        List<ClientCard> keyFacts = version.cards().stream().filter(ClientCard::keyFact).toList();
        int read = (int) keyFacts.stream().filter(c -> viewed(rows.get(c.id()))).count();
        List<ClientCard> withCheck = version.cards().stream().filter(c -> c.check() != null).toList();
        Map<UUID, Boolean> answers = new HashMap<>();
        int understood = 0;
        for (ClientCard c : withCheck) {
            ReadingProgress r = rows.get(c.id());
            Boolean counted = r == null ? null : r.getCorrectEver() != null ? r.getCorrectEver() : r.getCorrectFirst();
            if (counted != null) {
                answers.put(c.check().id(), counted);
                if (counted) {
                    understood++;
                }
            }
        }
        int percent = keyFacts.isEmpty() ? 0 : (int) Math.floor(100.0 * read / keyFacts.size());
        ReadingProgress last = rows.values().stream().filter(Reading::viewed)
                .max((a, b) -> a.getLastSeenAt().compareTo(b.getLastSeenAt())).orElse(null);
        Integer position = last == null ? null : version.cards().stream()
                .filter(c -> c.id().equals(last.getCardId())).map(ClientCard::position).findFirst().orElse(null);
        List<UUID> viewedIds = version.cards().stream().filter(c -> viewed(rows.get(c.id()))).map(ClientCard::id).toList();
        return new Progress(version.versionId(), keyFacts.size(), read, percent, withCheck.size(), understood,
                last == null ? null : last.getCardId(), position, viewedIds, answers,
                !keyFacts.isEmpty() && read == keyFacts.size());
    }

    /**
     * One client's writes take turns: the phone can send two at once, and both would otherwise find
     * no row for a card and insert it. Held until the transaction ends.
     */
    private void lock(UUID clientId) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "reading:" + clientId);
    }

    private boolean record(UUID clientId, VersionContent version, Map<UUID, ClientCard> cards,
                           Map<UUID, ReadingProgress> rows, UUID checkId, Integer option) {
        ClientCard card = cardOfCheck(version, checkId);
        validOption(card, option);
        ReadingProgress row = rows.computeIfAbsent(card.id(), id -> newRow(clientId, id, OffsetDateTime.now()));
        boolean right = option == card.check().correctIndex();
        if (row.getCorrectFirst() != null) {
            // A redo: the first answer is kept as it was, but a right answer now counts towards Understood
            if (right && !Boolean.TRUE.equals(row.getCorrectEver())) {
                row.setCorrectEver(true);
                progress.save(row);
            }
            return false;
        }
        row.setCorrectFirst(right);
        row.setCorrectEver(right);
        progress.save(row);
        return true;
    }

    private static ClientCard cardOfCheck(VersionContent version, UUID checkId) {
        return version.cards().stream()
                .filter(c -> c.check() != null && c.check().id().equals(checkId))
                .findFirst()
                .orElseThrow(() -> ApiException.unprocessable("unknown_check", "That check is not part of this version", "checkId"));
    }

    private static void validOption(ClientCard card, Integer option) {
        if (option == null || option < 0 || option >= card.check().options().size()) {
            throw ApiException.badRequest("invalid_option", "Choose one of the answers shown", "option");
        }
    }

    private VersionContent version(UUID versionId) {
        return content.readableVersion(versionId)
                .orElseThrow(() -> ApiException.notFound("version_not_found", "No such published content"));
    }

    private Map<UUID, ReadingProgress> rows(UUID clientId, Set<UUID> cardIds) {
        return progress.findByClientIdAndCardIdIn(clientId, cardIds).stream()
                .collect(Collectors.toMap(ReadingProgress::getCardId, Function.identity()));
    }

    private static Map<UUID, ClientCard> byId(VersionContent version) {
        return version.cards().stream().collect(Collectors.toMap(ClientCard::id, Function.identity()));
    }

    private static boolean viewed(ReadingProgress r) {
        return r != null && Boolean.TRUE.equals(r.getViewed());
    }

    private static ReadingProgress newRow(UUID clientId, UUID cardId, OffsetDateTime at) {
        ReadingProgress r = new ReadingProgress();
        r.setInsurerId(InsurerContext.require());
        r.setClientId(clientId);
        r.setCardId(cardId);
        r.setViewed(true);
        r.setFirstSeenAt(at);
        r.setLastSeenAt(at);
        return r;
    }
}
