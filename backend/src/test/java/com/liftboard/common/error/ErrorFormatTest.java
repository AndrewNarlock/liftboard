package com.liftboard.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.liftboard.common.web.RequestId;
import com.liftboard.support.WebLayerTestConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Proves that every kind of failure leaves the API in the one shared error format, and that a
 * server failure never leaks internal details.
 */
@WebMvcTest(controllers = ErrorFormatTest.ProbeController.class)
@Import({WebLayerTestConfig.class, ErrorFormatTest.ProbeController.class})
@WithMockUser
class ErrorFormatTest {

    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void invalidBodyListsEachRejectedField() throws Exception {
        expectProblem(postJson("{\"name\": \"\", \"count\": 0}"), 400, "VALIDATION_FAILED")
                .andExpect(jsonPath("$.type").value("urn:liftboard:problem:validation-failed"))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors", hasSize(2)))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].message").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'count')].message").exists());
    }

    @Test
    void unknownFieldIsRejectedAndNamed() throws Exception {
        expectProblem(postJson("{\"name\": \"squat\", \"count\": 1, \"isAdmin\": true}"), 400, "MALFORMED_REQUEST")
                .andExpect(jsonPath("$.detail").value("Unknown field 'isAdmin'."))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void brokenJsonIsRejectedWithoutEchoingParserInternals() throws Exception {
        expectProblem(postJson("{\"name\": "), 400, "MALFORMED_REQUEST")
                .andExpect(jsonPath("$.detail").value("The request body is missing or is not valid JSON."))
                .andExpect(content().string(not(containsString("jackson"))));
    }

    @Test
    void wrongValueTypeInBodyIsRejected() throws Exception {
        expectProblem(postJson("{\"name\": \"squat\", \"count\": \"many\"}"), 400, "MALFORMED_REQUEST");
    }

    @Test
    void missingBodyIsRejected() throws Exception {
        expectProblem(mockMvc.perform(post("/test/echo").contentType(MediaType.APPLICATION_JSON)), 400, "MALFORMED_REQUEST");
    }

    @Test
    void wrongPathVariableTypeNamesTheParameter() throws Exception {
        expectProblem(mockMvc.perform(get("/test/number/abc")), 400, "MALFORMED_REQUEST")
                .andExpect(jsonPath("$.detail").value("Parameter 'id' has an invalid value."));
    }

    @Test
    void invalidQueryParameterIsAValidationError() throws Exception {
        expectProblem(mockMvc.perform(get("/test/page").param("size", "500")), 400, "VALIDATION_FAILED")
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void missingRequiredQueryParameterIsRejected() throws Exception {
        expectProblem(mockMvc.perform(get("/test/page")), 400, "MALFORMED_REQUEST");
    }

    @Test
    void apiExceptionKeepsItsCodeAndSafeDetail() throws Exception {
        expectProblem(mockMvc.perform(get("/test/conflict")), 409, "CONFLICT")
                .andExpect(jsonPath("$.detail").value("That username is taken."));
    }

    @Test
    void unexpectedExceptionBecomesAGeneric500WithNoInternals() throws Exception {
        expectProblem(mockMvc.perform(get("/test/boom")), 500, "INTERNAL_ERROR")
                .andExpect(jsonPath("$.detail").value("Something went wrong on our side."))
                .andExpect(content().string(not(containsString("SELECT"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(content().string(not(containsString("com.liftboard"))));
    }

    @Test
    void accessDeniedInsideAControllerIsA403() throws Exception {
        expectProblem(mockMvc.perform(get("/test/forbidden")), 403, "FORBIDDEN");
    }

    @Test
    void unknownPathIsA404() throws Exception {
        expectProblem(mockMvc.perform(get("/test/does-not-exist")), 404, "NOT_FOUND");
    }

    @Test
    void wrongMethodIsA405ThatSaysWhichMethodsWork() throws Exception {
        expectProblem(mockMvc.perform(post("/test/boom")), 405, "METHOD_NOT_ALLOWED")
                .andExpect(header().string("Allow", containsString("GET")));
    }

    @Test
    void wrongContentTypeIsA415() throws Exception {
        expectProblem(mockMvc.perform(post("/test/echo").contentType(MediaType.TEXT_PLAIN).content("hello")),
                415, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void errorBodyAndResponseHeaderCarryTheSameRequestId() throws Exception {
        mockMvc.perform(get("/test/conflict").header(RequestId.HEADER, "client-trace-0001"))
                .andExpect(header().string(RequestId.HEADER, "client-trace-0001"))
                .andExpect(jsonPath("$.requestId").value("client-trace-0001"));
    }

    @Test
    void unsafeRequestIdFromTheClientIsReplaced() throws Exception {
        mockMvc.perform(get("/test/conflict").header(RequestId.HEADER, "bad id with spaces"))
                .andExpect(header().string(RequestId.HEADER, not(containsString(" "))))
                .andExpect(jsonPath("$.requestId").value(not(containsString(" "))));
    }

    private ResultActions postJson(String body) throws Exception {
        return mockMvc.perform(post("/test/echo").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Asserts the parts every error response must have, whatever caused it. */
    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").isString())
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.detail").isString())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.requestId").isString())
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist())
                .andExpect(header().exists(RequestId.HEADER));
    }

    /** Endpoints that exist only in this test, one per kind of failure. */
    @RestController
    @RequestMapping("/test")
    static class ProbeController {

        record Payload(@NotBlank @Size(max = 10) String name, @Min(1) int count) {
        }

        @PostMapping("/echo")
        Payload echo(@Valid @RequestBody Payload payload) {
            return payload;
        }

        @GetMapping("/number/{id}")
        int number(@PathVariable int id) {
            return id;
        }

        @GetMapping("/page")
        int page(@RequestParam @Max(50) int size) {
            return size;
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new ApiException(ErrorCode.CONFLICT, "That username is taken.");
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("could not execute statement: SELECT * FROM users WHERE id = 42");
        }

        @GetMapping("/forbidden")
        void forbidden() {
            throw new AccessDeniedException("moderators only");
        }
    }
}
