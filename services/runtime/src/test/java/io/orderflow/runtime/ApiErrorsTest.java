package io.orderflow.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class ApiErrorsTest {
    @RestController
    public static class Fixture {
        @GetMapping("/invalid")
        public void invalid() {
            throw new IllegalArgumentException("Invalid fixture");
        }

        @GetMapping("/conflict")
        public void conflict() {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "State conflict");
        }

        @GetMapping("/missing")
        public void missing() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found");
        }
    }

    @DataProvider
    public Object[][] errors() {
        return new Object[][]{{"/invalid", 400}, {"/conflict", 409}, {"/missing", 404}};
    }

    @Test(dataProvider = "errors")
    public void actualMvcResponseHasStableProblemShape(String path, int status) throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Fixture())
                .setControllerAdvice(new ApiErrors()).build();
        var response = mvc.perform(get(path).accept(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn().getResponse();
        assertEquals(response.getStatus(), status);
        assertTrue(MediaType.parseMediaType(response.getContentType())
                .isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertEquals(json.path("type").asText(), "urn:orderflow:problem:http-" + status);
        assertEquals(json.path("status").asInt(), status);
        assertTrue(json.path("title").isTextual() && !json.path("title").asText().isBlank());
        assertTrue(json.path("detail").isTextual() && !json.path("detail").asText().isBlank());
    }
}
