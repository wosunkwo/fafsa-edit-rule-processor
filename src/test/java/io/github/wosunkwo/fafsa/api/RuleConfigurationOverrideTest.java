package io.github.wosunkwo.fafsa.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the central design claim: an operator can retune or suspend an edit from configuration
 * alone, with no code change and no redeploy of new logic.
 *
 * <p>Here EDIT-006 is switched off and EDIT-001 is downgraded to a warning. The same application
 * that {@link ValidationControllerTest} sees as INVALID now comes back as VALID_WITH_WARNINGS.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "fafsa.rules.EDIT-006.enabled=false",
        "fafsa.rules.EDIT-001.severity=WARNING"
})
class RuleConfigurationOverrideTest {

    private static final String UNDERAGE_IN_UNKNOWN_STATE = """
            {
              "studentInfo": {
                "firstName": "John",
                "lastName": "Doe",
                "ssn": "123456789",
                "dateOfBirth": "2015-01-01"
              },
              "dependencyStatus": "independent",
              "maritalStatus": "single",
              "household": { "numberInHousehold": 2, "numberInCollege": 1 },
              "income": { "studentIncome": 0 },
              "stateOfResidence": "XX"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("a disabled rule stops contributing violations but is still reported")
    void disabledRuleIsReportedNotHidden() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UNDERAGE_IN_UNKNOWN_STATE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruleResults[?(@.ruleId=='EDIT-006')].status")
                        .value("DISABLED"))
                .andExpect(jsonPath("$.violations[?(@.ruleId=='EDIT-006')]", hasSize(0)));
    }

    @Test
    @DisplayName("a downgraded rule warns instead of blocking, changing the overall verdict")
    void downgradedRuleNoLongerBlocks() throws Exception {
        mockMvc.perform(post("/api/v1/applications/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UNDERAGE_IN_UNKNOWN_STATE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.violations[?(@.ruleId=='EDIT-001')].severity")
                        .value("WARNING"))
                .andExpect(jsonPath("$.overallStatus").value("VALID_WITH_WARNINGS"));
    }

    @Test
    @DisplayName("the rule catalogue reflects the overrides rather than the code defaults")
    void catalogueReflectsOverrides() throws Exception {
        mockMvc.perform(get("/api/v1/rules"))
                .andExpect(jsonPath("$[?(@.id=='EDIT-001')].severity").value("WARNING"))
                .andExpect(jsonPath("$[?(@.id=='EDIT-006')].enabled").value(false));
    }
}
