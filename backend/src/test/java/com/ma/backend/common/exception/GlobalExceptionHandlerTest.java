package com.ma.backend.common.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new DummyController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void mapsCommonClientErrorsAndRateLimitsWithoutReturning500() throws Exception {
        mockMvc.perform(post("/test/body")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(get("/test/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(get("/test/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(get("/test/illegal"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only JPEG allowed"));

        mockMvc.perform(get("/test/body"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));

        mockMvc.perform(post("/test/body")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error").value("UNSUPPORTED_MEDIA_TYPE"));

        mockMvc.perform(get("/test/too-large"))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.error").value("PAYLOAD_TOO_LARGE"));

        mockMvc.perform(get("/test/rate-limit"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("TOO_MANY_REQUESTS"));
    }

    @RestController
    static class DummyController {

        @PostMapping(value = "/test/body", consumes = MediaType.APPLICATION_JSON_VALUE)
        public String body(@Valid @RequestBody Payload payload) {
            return payload.name();
        }

        @org.springframework.web.bind.annotation.GetMapping("/test/param")
        public String param(@RequestParam String requiredParam) {
            return requiredParam;
        }

        @org.springframework.web.bind.annotation.GetMapping("/test/header")
        public String header(@RequestHeader("X-Required") String header) {
            return header;
        }

        @org.springframework.web.bind.annotation.GetMapping("/test/illegal")
        public String illegal() {
            throw new IllegalArgumentException("Only JPEG allowed");
        }

        @org.springframework.web.bind.annotation.GetMapping("/test/too-large")
        public String tooLarge() {
            throw new MaxUploadSizeExceededException(5_242_880L);
        }

        @org.springframework.web.bind.annotation.GetMapping("/test/rate-limit")
        public String rateLimit() {
            throw new RateLimitExceededException("Slow down");
        }

        record Payload(@NotBlank String name) {}
    }
}
