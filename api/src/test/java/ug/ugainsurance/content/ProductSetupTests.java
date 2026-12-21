package ug.ugainsurance.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.StaffAuth;
import ug.ugainsurance.staff.StaffSignInService;

/**
 * Payment rules and claim types edited from the dashboard (FR-S-10): checked, kept to the fields the app reads, and
 * applied at once while a product has no published content. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class ProductSetupTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaffSignInService signIn;

    String code = "zz-setup-" + System.nanoTime();

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from products where code = ?", code);
    }

    private Map<String, Object> product(Object extraKey, Object extraValue) {
        Map<String, Object> m = new java.util.HashMap<>(Map.of("code", code, "name", "Setup test", "category", "funeral", "businessClass", "life",
                "claimNoticeDays", 90, "paymentFrequencies", List.of("monthly", "yearly")));
        if (extraKey != null) {
            m.put((String) extraKey, extraValue);
        }
        return m;
    }

    private Map<String, Object> claimType(String code) {
        return Map.of("code", code, "label", "The insured person died", "health", false, "description", "For the family.",
                "stray", "never kept",
                "checklist", List.of(Map.of("key", "death", "label", "Death certificate", "kind", "death_certificate", "required", true, "x", 1),
                        Map.of("key", "photo", "label", "Photo of the scene", "required", false, "photo", true)));
    }

    @Test
    void paymentRulesAndClaimTypesAreSavedCheckedAndStrippedToWhatTheAppReads() throws Exception {
        staff(post("/v1/staff/products"), product("graceDays", 999), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_grace"));
        staff(post("/v1/staff/products"), product("claimTypes", List.of(claimType("Bad Code"))), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_claim_type"));
        staff(post("/v1/staff/products"), product("claimTypes", List.of(claimType("death"), claimType("death"))), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest());

        Map<String, Object> in = product("claimTypes", List.of(claimType("death")));
        in.put("graceDays", 14);
        in.put("pauseDays", 20);
        in.put("cancelAfterDays", 60);
        staff(post("/v1/staff/products"), in, StaffAuth.ADMINISTRATOR).andExpect(status().isCreated())
                .andExpect(jsonPath("$.graceDays").value(14)).andExpect(jsonPath("$.cancelAfterDays").value(60))
                .andExpect(jsonPath("$.claimTypes[0].code").value("death")).andExpect(jsonPath("$.claimTypes[0].stray").doesNotExist())
                .andExpect(jsonPath("$.claimTypes[0].checklist[0].x").doesNotExist())
                .andExpect(jsonPath("$.claimTypes[0].checklist[1].photo").value(true));
        assertThat(jdbc.queryForObject("select grace_days from products where code = ?", Integer.class, code)).isEqualTo(14);

        // Not live yet, so an edit applies at once; leaving the rules out leaves them as they were
        UUID id = jdbc.queryForObject("select id from products where code = ?", UUID.class, code);
        staff(put("/v1/staff/products/" + id), product("name", "Setup test renamed"), StaffAuth.ADMINISTRATOR).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Setup test renamed")).andExpect(jsonPath("$.graceDays").value(14))
                .andExpect(jsonPath("$.claimTypes[0].code").value("death"));
        staff(put("/v1/staff/products/" + id), product("claimTypes", List.of()), StaffAuth.ADMINISTRATOR).andExpect(status().isOk())
                .andExpect(jsonPath("$.claimTypes.length()").value(0));
    }

    private ResultActions staff(MockHttpServletRequestBuilder req, Object body, String subject) throws Exception {
        req.header("X-Insurer", "demo").with(as(signIn, subject));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }
}
