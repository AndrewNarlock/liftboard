package com.liftboard.system.api;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.support.WebLayerTestConfig;
import com.liftboard.system.domain.SystemStatus;
import com.liftboard.system.service.SystemStatusService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SystemStatusController.class)
@Import(WebLayerTestConfig.class)
class SystemStatusControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SystemStatusService service;

    @Test
    void reportsUpWithVersionAndIsoTimeWithoutAToken() throws Exception {
        given(service.check()).willReturn(new SystemStatus("0.1.0", Instant.parse("2026-11-11T09:30:00Z")));

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.version").value("0.1.0"))
                .andExpect(jsonPath("$.serverTime").value("2026-11-11T09:30:00Z"))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void answers503InTheSharedErrorFormatWhenTheServiceIsDown() throws Exception {
        given(service.check()).willThrow(
                new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "The service is temporarily unavailable."));

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("The service is temporarily unavailable."))
                .andExpect(jsonPath("$.status").value(503));
    }
}
