package ug.ugainsurance.staff;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ug.ugainsurance.StaffAuth;

/** The audit log screen (FR-S-06): who may read it, what a search finds, and the chain check. Uses the local database. */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class AuditSearchTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaffSignInService signIn;

    @Test
    void onlyTheComplianceOfficerAndAdministratorsMayRead() throws Exception {
        mvc.perform(get("/v1/staff/audit").header("X-Insurer", "demo").with(as(signIn, StaffAuth.CLAIMS_OFFICER))).andExpect(status().isForbidden());
        mvc.perform(get("/v1/staff/audit").header("X-Insurer", "demo").with(as(signIn, StaffAuth.COMPLIANCE_OFFICER))).andExpect(status().isOk());
    }

    @Test
    void aSearchFiltersByActionAndPagesFiftyAtATime() throws Exception {
        // Opening the audit screen itself is not logged, but staff sign-ins and other tests have left rows
        mvc.perform(get("/v1/staff/audit?action=zzz-no-such-action").header("X-Insurer", "demo").with(as(signIn, StaffAuth.ADMINISTRATOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(0)).andExpect(jsonPath("$.next").doesNotExist());
        mvc.perform(get("/v1/staff/audit").header("X-Insurer", "demo").with(as(signIn, StaffAuth.ADMINISTRATOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(50)))
                .andExpect(jsonPath("$.lines[0].seq").isNumber());
        UUID nobody = UUID.randomUUID();
        mvc.perform(get("/v1/staff/audit?actorId=" + nobody).header("X-Insurer", "demo").with(as(signIn, StaffAuth.ADMINISTRATOR)))
                .andExpect(jsonPath("$.lines.length()").value(0));
    }

    @Test
    void theChainCheckReportsIntact() throws Exception {
        mvc.perform(post("/v1/staff/audit/verify").header("X-Insurer", "demo").with(as(signIn, StaffAuth.COMPLIANCE_OFFICER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.intact").value(true));
    }
}
