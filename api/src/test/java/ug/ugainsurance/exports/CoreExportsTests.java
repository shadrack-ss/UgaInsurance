package ug.ugainsurance.exports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ug.ugainsurance.StaffAuth;
import ug.ugainsurance.staff.StaffSignInService;

/** The core-system CSV export (FR-S-05, EIR-05): who may download, what the files hold, and that cells cannot run as formulas. */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class CoreExportsTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaffSignInService signIn;

    @Test
    void aCellThatLooksLikeAFormulaIsShownNotRun() {
        assertThat(CoreExports.cell("=HYPERLINK(\"http://x\")")).isEqualTo("\"'=HYPERLINK(\"\"http://x\"\")\"");
        assertThat(CoreExports.cell("+256772000111")).isEqualTo("'+256772000111");
        assertThat(CoreExports.cell("@cmd")).isEqualTo("'@cmd");
        assertThat(CoreExports.cell("Wakiso, Uganda")).isEqualTo("\"Wakiso, Uganda\"");
        assertThat(CoreExports.cell("plain")).isEqualTo("plain");
        assertThat(CoreExports.cell(null)).isEmpty();
    }

    @Test
    void onlyFinanceAndAdministratorsMayDownload() throws Exception {
        mvc.perform(get("/v1/staff/exports/policies.csv").header("X-Insurer", "demo").with(as(signIn, StaffAuth.CLAIMS_OFFICER)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/v1/staff/exports/nonsense.csv").header("X-Insurer", "demo").with(as(signIn, StaffAuth.ADMINISTRATOR)))
                .andExpect(status().isNotFound());
    }

    @Test
    void eachFileHasItsHeaderAndTheDownloadIsLogged() throws Exception {
        int before = jdbc.queryForObject("select count(*) from audit_events where action = 'core_export_downloaded'", Integer.class);
        for (String kind : new String[] {"policies", "payments", "claims"}) {
            String body = mvc.perform(get("/v1/staff/exports/" + kind + ".csv?since=2020-01-01").header("X-Insurer", "demo")
                            .with(as(signIn, StaffAuth.ADMINISTRATOR)))
                    .andExpect(status().isOk()).andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(kind)))
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).startsWith(switch (kind) {
                case "policies" -> "policy_number,client_id,client_name,client_phone,product,status";
                case "payments" -> "receipt_no,policy_number,client_id,amount_ugx";
                default -> "claim_number,policy_number,client_id,type,status";
            });
            // Never the free text a client wrote about a claim
            assertThat(body.split("\r\n")[0]).doesNotContain("description");
        }
        assertThat(jdbc.queryForObject("select count(*) from audit_events where action = 'core_export_downloaded'", Integer.class))
                .isEqualTo(before + 3);
    }
}
