package com.cpdts.web;

import com.cpdts.support.CpdtsIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

class AuditLogEndpointTest extends CpdtsIntegrationTest {
    @AfterEach void cleanup(){deleteAllTestUsers();}
    @Test void adminReadIsScopedMinimizedAndViewerDenied() throws Exception {
        String email=uniqueEmail("audit-admin"), viewer=uniqueEmail("audit-viewer");
        long admin=insertUser(email,"test password 123","ACTIVE",false);
        long viewerId=insertUser(viewer,"test password 123","ACTIVE",false);
        addMembership(admin,"JMX","COMPANY_ADMIN","ACTIVE");addMembership(viewerId,"JMX","VIEWER","ACTIVE");
        long jmx=companyId("JMX"),kam=companyId("KAM");
        jdbc.update("INSERT INTO audit_logs(company_id,actor_user_id,action,entity_type,reason) VALUES (?,?,'AUDIT_TEST_JMX','TEST','sensitive test reason')",jmx,admin);
        jdbc.update("INSERT INTO audit_logs(company_id,actor_user_id,action,entity_type) VALUES (?,?,'AUDIT_TEST_KAM','TEST')",kam,admin);
        MockHttpSession session=login(email);
        String path="/api/v1/companies/"+jmx+"/audit-log";
        String body=mockMvc.perform(get(path).param("action","AUDIT_TEST_JMX").session(session))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].action").value("AUDIT_TEST_JMX"))
            .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("sensitive test reason","AUDIT_TEST_KAM","before_data","after_data");
        mockMvc.perform(get("/api/v1/companies/"+kam+"/audit-log").session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get(path).session(login(viewer))).andExpect(status().isForbidden());
        mockMvc.perform(get(path).session(session).param("size","101")).andExpect(status().isBadRequest());
    }
    private MockHttpSession login(String email) throws Exception {
        return (MockHttpSession)mockMvc.perform(post("/api/v1/auth/login").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\""+email+"\",\"password\":\"test password 123\"}"))
            .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }
}
