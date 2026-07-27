package io.github.wosunkwo.fafsa.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests through the real Spring context, so rule discovery, JSON binding, and error
 * translation are all exercised together.
 *
 * <p>The two payloads below are copied verbatim from the assignment brief. Asserting against the
 * brief's own examples is the most direct evidence that the service does what was asked.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ValidationControllerTest {

    private static final String VALID_APPLICATION = """
            {
              "studentInfo": {
                "firstName": "Jane",
                "lastName": "Smith",
                "ssn": "123456789",
                "dateOfBirth": "2003-05-15"
              },
              "dependencyStatus": "dependent",
              "maritalStatus": "single",
              "household": {
                "numberInHousehold": 4,
                "numberInCollege": 1
              },
              "income": {
                "studentIncome": 5000,
                "parentIncome": 65000
              },
              "stateOfResidence": "CA"
            }
            """;

    private static final String INVALID_APPLICATION = """
            {
              "studentInfo": {
                "firstName": "John",
                "lastName": "Doe",
                "ssn": "invalid",
                "dateOfBirth": "2015-01-01"
              },
              "dependencyStatus": "dependent",
              "maritalStatus": "married",
              "household": {
                "numberInHousehold": 2,
                "numberInCollege": 5
              },
              "income": {
                "studentIncome": -1000
              },
              "stateOfResidence": "XX"
            }
            """;

    /**
     * The brief's valid application with both gate fields removed, and parent income with them.
     * Complete enough to pass every other edit, so any violation reported is EDIT-008's.
     */
    private static final String MISSING_GATE_FIELDS_APPLICATION = """
            {
              "studentInfo": {
                "firstName": "Jane",
                "lastName": "Smith",
                "ssn": "123456789",
                "dateOfBirth": "2003-05-15"
              },
              "household": {
                "numberInHousehold": 4,
                "numberInCollege": 1
              },
              "income": {
                "studentIncome": 5000
              },
              "stateOfResidence": "CA"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("accepts the brief's valid application with no violations")
    void validatesValidApplication() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_APPLICATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStatus").value("VALID"))
                .andExpect(jsonPath("$.violations", hasSize(0)))
                .andExpect(jsonPath("$.summary.rulesEvaluated").value(8))
                .andExpect(jsonPath("$.summary.rulesFailed").value(0))
                // EDIT-007 does not apply to a single student.
                .andExpect(jsonPath("$.summary.rulesSkipped").value(1));
    }

    @Test
    @DisplayName("reports every violation the brief lists for its invalid application")
    void reportsAllViolationsForInvalidApplication() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_APPLICATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStatus").value("INVALID"))
                // Age, SSN, parent income, negative income, household, state, spouse.
                .andExpect(jsonPath("$.summary.rulesFailed").value(7))
                .andExpect(jsonPath("$.violations[*].ruleId", containsInAnyOrder(
                        "EDIT-001", "EDIT-002", "EDIT-003", "EDIT-004", "EDIT-005", "EDIT-006",
                        "EDIT-007")));
    }

    @Test
    @DisplayName("returns a violation carrying a field, a message, and how to fix it")
    void violationsAreActionable() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_APPLICATION))
                .andExpect(jsonPath("$.violations[0].field").isNotEmpty())
                .andExpect(jsonPath("$.violations[0].message").isNotEmpty())
                .andExpect(jsonPath("$.violations[0].remediation").isNotEmpty())
                .andExpect(jsonPath("$.violations[0].severity").isNotEmpty());
    }

    @Test
    @DisplayName("reports the outcome of every rule, not only the failures")
    void reportsEveryRuleOutcome() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_APPLICATION))
                .andExpect(jsonPath("$.ruleResults", hasSize(8)))
                .andExpect(jsonPath("$.ruleResults[*].ruleId", containsInAnyOrder(
                        "EDIT-001", "EDIT-002", "EDIT-003", "EDIT-004", "EDIT-005", "EDIT-006",
                        "EDIT-007", "EDIT-008")));
    }

    /**
     * Regression test for a fail-open found by exercising the running service: omitting
     * {@code dependencyStatus} used to make EDIT-003 skip rather than fire, so an application with
     * no parent income came back {@code VALID}. EDIT-008 now owns the gate field.
     */
    @Test
    @DisplayName("an omitted gate field is a violation, not a silently skipped rule")
    void omittedGateFieldCannotSuppressAConditionalRule() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MISSING_GATE_FIELDS_APPLICATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStatus").value("INVALID"))
                .andExpect(jsonPath("$.violations[?(@.ruleId=='EDIT-008')].field",
                        containsInAnyOrder("dependencyStatus", "maritalStatus")))
                // EDIT-003 still skips, but the reason it skipped is now itself reported.
                .andExpect(jsonPath("$.ruleResults[?(@.ruleId=='EDIT-003')].status")
                        .value("SKIPPED"));
    }

    @Test
    @DisplayName("validates a batch in one request")
    void validatesBatch() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[" + VALID_APPLICATION + "," + INVALID_APPLICATION + "]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].overallStatus").value("VALID"))
                .andExpect(jsonPath("$[1].overallStatus").value("INVALID"));
    }

    @Test
    @DisplayName("rejects an empty batch")
    void rejectsEmptyBatch() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("publishes the active rule catalogue")
    void publishesRuleCatalogue() throws Exception {
        mockMvc.perform(get("/api/v1/rules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].id").value("EDIT-001"))
                .andExpect(jsonPath("$[0].description").isNotEmpty())
                .andExpect(jsonPath("$[0].severity").value("ERROR"))
                .andExpect(jsonPath("$[0].enabled").value(true));
    }

    @Test
    @DisplayName("rejects malformed JSON as a bad request, not a validation failure")
    void rejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ this is not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Malformed request body"))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    @DisplayName("rejects an unrecognised enum value as a bad request")
    void rejectsUnknownEnumValue() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dependencyStatus": "somewhat-dependent"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Malformed request body"));
    }

    @Test
    @DisplayName("rejects an unparseable date as a bad request")
    void rejectsUnparseableDate() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentInfo": {"dateOfBirth": "15-05-2003"}}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("treats an empty application as invalid rather than unprocessable")
    void handlesEmptyApplication() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStatus").value("INVALID"));
    }

    @Test
    @DisplayName("accepts marital status in any casing")
    void acceptsCaseInsensitiveEnums() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_APPLICATION.replace("\"single\"", "\"SINGLE\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStatus").value("VALID"));
    }
}
