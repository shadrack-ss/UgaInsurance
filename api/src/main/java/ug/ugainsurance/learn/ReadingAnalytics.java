package ug.ugainsurance.learn;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.learn.domain.CardViewEvent;
import ug.ugainsurance.learn.infrastructure.CardViewEventRepository;
import ug.ugainsurance.privacy.Consents;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * How long each card stays open, and check answers, against a random device ID that is not the
 * client's account or login device (FR-L-09; SRS 3.3 level 1). Kept 12 months, seen by the
 * content team as totals only. A signed-in client's phone sends these only if the client
 * turned reading analytics on (FR-A-04); without that consent they are dropped here too.
 */
@Service
public class ReadingAnalytics {

    public static final int MAX_EVENTS = 100;
    public static final int MAX_SECONDS = 3600;
    public static final int KEEP_MONTHS = 12;
    private static final Pattern RANDOM_ID = Pattern.compile("^[0-9a-fA-F-]{32,36}$");

    public record Event(UUID cardId, Integer seconds, Boolean checkCorrect) {
    }

    public record Batch(String deviceId, List<Event> events) {
    }

    public record Accepted(int accepted) {
    }

    private final PublishedContent content;
    private final CardViewEventRepository events;
    private final Consents consents;

    ReadingAnalytics(PublishedContent content, CardViewEventRepository events, Consents consents) {
        this.content = content;
        this.events = events;
        this.consents = consents;
    }

    @Transactional
    public Accepted record(Optional<UUID> clientId, Batch batch) {
        if (batch.deviceId() == null || !RANDOM_ID.matcher(batch.deviceId()).matches()) {
            throw ApiException.badRequest("invalid_device_id", "Send the phone's random reading ID", "deviceId");
        }
        List<Event> list = batch.events() == null ? List.of() : batch.events();
        if (list.size() > MAX_EVENTS) {
            throw ApiException.badRequest("too_many_events", "Send at most " + MAX_EVENTS + " events at a time", "events");
        }
        if (clientId.isPresent() && !consents.status(clientId.get()).analytics()) {
            return new Accepted(0);
        }
        Set<UUID> known = content.readableCardIds(list.stream().map(Event::cardId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        UUID insurer = InsurerContext.require();
        int n = 0;
        for (Event e : list) {
            if (e.cardId() == null || !known.contains(e.cardId()) || e.seconds() == null || e.seconds() < 0) {
                continue;   // a card since removed, or a broken event: nothing to learn from it
            }
            CardViewEvent row = new CardViewEvent();
            row.setInsurerId(insurer);
            row.setDeviceRandomId(batch.deviceId().toLowerCase());
            row.setCardId(e.cardId());
            row.setSeconds(Math.min(e.seconds(), MAX_SECONDS));
            row.setCheckCorrect(e.checkCorrect());
            events.save(row);
            n++;
        }
        return new Accepted(n);
    }

    /** Deletes events older than 12 months (SRS 3.3 level 1). */
    @Transactional
    public int deleteExpired() {
        return events.deleteOlderThan(OffsetDateTime.now().minusMonths(KEEP_MONTHS));
    }
}
