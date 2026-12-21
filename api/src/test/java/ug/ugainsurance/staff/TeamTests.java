package ug.ugainsurance.staff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.StaffAuth;

/**
 * Roles, limits and the health-data permission (FR-S-11): an administrator asks, a second one agrees, the ceiling is
 * respected, and moving someone out of a health-eligible role takes the permission with it. Uses a staff member made
 * for the test, so the demo team is untouched. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class TeamTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaffSignInService signIn;

    UUID insurer;
    UUID person;

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        person = jdbc.queryForObject("insert into staff_users (insurer_id, role, first_name, surname, email, approval_limit_ugx) "
                + "values (?, 'claims_officer', 'Zed', 'Team', ?, 1000000) returning id", UUID.class, insurer,
                "zz-team-" + UUID.randomUUID() + "@demo.ugainsurance.test");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from staff_permission where staff_id = ?", person);
        jdbc.update("delete from approval where entity = 'staff_users' and entity_id = ?", person);
        jdbc.update("delete from staff_users where id = ?", person);
    }

    @Test
    void onlyAdministratorsSeeTheTeam() throws Exception {
        staff(get("/v1/staff/team"), null, StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isForbidden());
        staff(get("/v1/staff/team"), null, StaffAuth.ADMINISTRATOR).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + person + "')].role").value("claims_officer"));
    }

    @Test
    void aLimitStaysUnderTheRolesCeilingAndNeedsASecondAdministrator() throws Exception {
        staff(post("/v1/staff/team/" + person + "/limit"), Map.of("limitUgx", 6_000_000, "reason", "Busy season, more claims"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("above_ceiling"));
        JsonNode asked = read(staff(post("/v1/staff/team/" + person + "/limit"), Map.of("limitUgx", 3_000_000, "reason", "Busy season, more claims"),
                StaffAuth.ADMINISTRATOR).andExpect(status().isOk()));
        assertThat(limit()).isEqualTo(1_000_000);   // nothing changes on one person's say
        staff(post("/v1/staff/team/" + person + "/limit"), Map.of("limitUgx", 2_000_000, "reason", "Changed my mind"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("approval_pending"));
        String id = asked.get("id").asString();
        staff(post("/v1/staff/approvals/" + id + "/approve"), Map.of("reason", "ok"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("own_request"));
        staff(post("/v1/staff/approvals/" + id + "/approve"), Map.of("reason", "Agreed"), StaffAuth.ADMINISTRATOR2).andExpect(status().isOk());
        assertThat(limit()).isEqualTo(3_000_000);
        staff(get("/v1/staff/team"), null, StaffAuth.ADMINISTRATOR)
                .andExpect(jsonPath("$[?(@.id=='" + person + "')].pending.length()").value(0));
    }

    @Test
    void theHealthPermissionIsGrantedByASecondAdministratorAndEndsWhenTheRoleLeavesTheEligibleOnes() throws Exception {
        UUID underwriter = jdbc.queryForObject("select id from staff_users where id = ?", UUID.class, person);
        jdbc.update("update staff_users set role = 'finance_officer' where id = ?", person);
        staff(post("/v1/staff/team/" + person + "/health"), Map.of("grant", true, "reason", "Needs to assess illness claims"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("not_eligible"));
        jdbc.update("update staff_users set role = 'underwriter' where id = ?", underwriter);

        String grant = read(staff(post("/v1/staff/team/" + person + "/health"), Map.of("grant", true, "reason", "Needs to assess illness claims"),
                StaffAuth.ADMINISTRATOR).andExpect(status().isOk())).get("id").asString();
        assertThat(holds()).isFalse();
        staff(get("/v1/staff/team"), null, StaffAuth.ADMINISTRATOR)
                .andExpect(jsonPath("$[?(@.id=='" + person + "')].pending[0].summary").value("Give the health-data permission"));
        staff(post("/v1/staff/approvals/" + grant + "/approve"), Map.of("reason", "Agreed"), StaffAuth.ADMINISTRATOR2).andExpect(status().isOk());
        assertThat(holds()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from staff_permission where staff_id = ? and granted_by <> staff_id and approval_id is not null",
                Integer.class, person)).isEqualTo(1);

        // Moving them to a role that cannot hold it takes it away with the role
        String role = read(staff(post("/v1/staff/team/" + person + "/role"), Map.of("role", "content_editor", "reason", "Moving to the content team"),
                StaffAuth.ADMINISTRATOR).andExpect(status().isOk())).get("id").asString();
        staff(post("/v1/staff/approvals/" + role + "/approve"), Map.of("reason", "Agreed"), StaffAuth.ADMINISTRATOR2).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select role from staff_users where id = ?", String.class, person)).isEqualTo("content_editor");
        assertThat(holds()).isFalse();
    }

    @Test
    void aPermissionCanBeWithdrawnAndNobodyChangesTheirOwnRole() throws Exception {
        jdbc.update("update staff_users set role = 'underwriter' where id = ?", person);
        staff(post("/v1/staff/team/" + person + "/health"), Map.of("grant", false, "reason", "No longer needs it"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("no_change"));
        UUID me = jdbc.queryForObject("select id from staff_users where email = 'administrator@demo.ugainsurance.test'", UUID.class);
        staff(post("/v1/staff/team/" + me + "/role"), Map.of("role", "claims_manager", "reason", "I would like more power"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("own_role"));
    }

    private long limit() {
        return jdbc.queryForObject("select approval_limit_ugx from staff_users where id = ?", Long.class, person);
    }

    private boolean holds() {
        return jdbc.queryForObject("select count(*) from staff_permission where staff_id = ? and permission = 'health_data' and withdrawn_at is null",
                Integer.class, person) > 0;
    }

    private ResultActions staff(MockHttpServletRequestBuilder req, Object body, String subject) throws Exception {
        req.header("X-Insurer", "demo").with(as(signIn, subject));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
