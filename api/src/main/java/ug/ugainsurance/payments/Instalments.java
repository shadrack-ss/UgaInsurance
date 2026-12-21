package ug.ugainsurance.payments;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.Policies;
import ug.ugainsurance.applications.Policies.PolicyRef;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.payments.domain.PaymentSchedule;
import ug.ugainsurance.payments.infrastructure.PaymentScheduleRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * Instalments over the life of a policy (FR-M-05, FR-M-06): a reminder 3 days before one is due,
 * a missed one starts a grace period (the product's grace days), and when grace ends unpaid the
 * policy is paused. Cancelling is never automatic: it needs a second staff member (SDD 2.6).
 * Messages carry no amounts (FR-N-04).
 */
@Component
class Instalments {

    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");
    static final int REMIND_DAYS_BEFORE = 3;

    private final PaymentScheduleRepository schedule;
    private final Policies policies;
    private final PublishedContent content;
    private final ClientDirectory clients;
    private final Notices notices;

    Instalments(PaymentScheduleRepository schedule, Policies policies, PublishedContent content, ClientDirectory clients,
                Notices notices) {
        this.schedule = schedule;
        this.policies = policies;
        this.content = content;
        this.clients = clients;
        this.notices = notices;
    }

    /** What one run did, for the tests and the log. */
    record Result(int reminded, int late, int paused) {
    }

    @Transactional
    public Result run() {
        LocalDate today = LocalDate.now(KAMPALA);
        int reminded = 0;
        int late = 0;
        int paused = 0;

        for (PaymentSchedule s : schedule.findByStatusAndDueDateBetweenAndRemindedAtIsNull("due", today, today.plusDays(REMIND_DAYS_BEFORE))) {
            Boolean sent = InsurerContext.callAs(s.getInsurerId(), () -> {
                PolicyRef p = policies.find(s.getPolicyId()).map(i -> ref(i.id(), i.clientId(), i.number(), i.status())).orElse(null);
                if (p == null || !Policies.ACTIVE.equals(p.status())) {
                    return false;
                }
                tell(p, "instalment_due", "UgaInsurance: an instalment on policy " + p.number() + " is due on " + s.getDueDate()
                        + ". Open the app to pay.", "An instalment on policy " + p.number() + " is due on " + s.getDueDate() + ".");
                s.setRemindedAt(OffsetDateTime.now());
                schedule.save(s);
                return true;
            });
            reminded += sent ? 1 : 0;
        }

        for (PaymentSchedule s : schedule.findByStatusAndDueDateBefore("due", today)) {
            Boolean missed = InsurerContext.callAs(s.getInsurerId(), () -> {
                var info = policies.find(s.getPolicyId()).orElse(null);
                if (info == null || !java.util.Set.of(Policies.ACTIVE, "grace_period").contains(info.status())) {
                    return false;
                }
                s.setStatus("late");
                s.setLateNotifiedAt(OffsetDateTime.now());
                schedule.save(s);
                if (Policies.ACTIVE.equals(info.status())) {
                    LocalDate until = s.getDueDate().plusDays(content.graceDays(info.productId()));
                    policies.enterGrace(info.id(), until);
                    tell(ref(info.id(), info.clientId(), info.number(), info.status()), "instalment_missed",
                            "UgaInsurance: an instalment on policy " + info.number() + " was not paid. Pay by " + until
                                    + " to keep your cover. Open the app to pay.",
                            "An instalment on policy " + info.number() + " was not paid. Pay by " + until + " to keep your cover.");
                }
                return true;
            });
            late += missed ? 1 : 0;
        }

        for (PolicyRef p : policies.withStatus("grace_period")) {
            if (p.graceUntil() != null && p.graceUntil().isBefore(today)) {
                InsurerContext.callAs(p.insurerId(), () -> {
                    policies.pause(p.id());
                    tell(p, "policy_paused", "UgaInsurance: your cover on policy " + p.number() + " is paused because instalments were not paid. "
                            + "Open the app to pay and restart it.", "Your cover on policy " + p.number() + " is paused. Pay what is overdue to restart it.");
                    return null;
                });
                paused++;
            }
        }
        return new Result(reminded, late, paused);
    }

    private static PolicyRef ref(java.util.UUID id, java.util.UUID clientId, String number, String status) {
        return new PolicyRef(id, null, clientId, null, number, status, null, null);
    }

    private void tell(PolicyRef p, String template, String sms, String inApp) {
        clients.find(p.clientId()).ifPresent(c -> notices.tell(c.id(), c.phone(), template, sms, inApp));
    }

    @Component
    @ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
    static class Job {

        private final Instalments instalments;

        Job(Instalments instalments) {
            this.instalments = instalments;
        }

        @Scheduled(cron = "0 10 7 * * *", zone = "Africa/Kampala")
        @SchedulerLock(name = "instalments", lockAtMostFor = "PT15M")
        void run() {
            instalments.run();
        }
    }
}
