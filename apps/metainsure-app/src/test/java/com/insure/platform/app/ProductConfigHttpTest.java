package com.insure.platform.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.app.config.WebExceptionHandler;
import com.insure.platform.common.web.TraceIdFilter;
import com.insure.platform.config.api.ProductConfigController;
import com.insure.platform.config.service.ActiveConfigService;
import com.insure.platform.config.service.ProductVersionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductConfigHttpTest {
    @Test
    void malformedJsonHasStructuredClientErrorAndGeneratedTraceId() throws Exception {
        var versions = mock(ProductVersionService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new ProductConfigController(versions, mock(ActiveConfigService.class)))
                .setControllerAdvice(new WebExceptionHandler())
                .addFilters(new TraceIdFilter())
                .build();
        var response = mvc.perform(post("/api/v1/products/configs/publish")
                        .contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Trace-Id", matchesPattern("[a-f0-9-]{36}")))
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andReturn().getResponse();
        var body = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(body.get("traceId").asText()).isEqualTo(response.getHeader("X-Trace-Id"));
        verifyNoInteractions(versions);
    }
}
