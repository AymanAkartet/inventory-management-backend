package com.ayman.inventorymanagementsystem.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.entity.MovementType;
import com.ayman.inventorymanagementsystem.entity.Product;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;
import com.ayman.inventorymanagementsystem.repository.ProductRepository;
import com.ayman.inventorymanagementsystem.repository.StockMovementRepository;
import com.ayman.inventorymanagementsystem.security.PasswordPolicy;
import com.ayman.inventorymanagementsystem.service.StockMovementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void resourceNotFoundReturns404WithExistingMessageShape() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(content().json("{\"status\":404,\"message\":\"Product not found\"}"));
    }

    @Test
    void invalidPasswordReturns400WithFixedMessageWithoutPasswordOrLogLeak() throws Exception {
        Logger handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
        logAppender.start();
        handlerLogger.addAppender(logAppender);

        String submittedPassword = "secret!";
        try {
            MvcResult result = mockMvc.perform(post("/test/password")
                            .param("password", submittedPassword))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.message")
                            .value("Password must be between 8 and 72 UTF-8 bytes"))
                    .andReturn();

            String body = result.getResponse().getContentAsString();
            assertFalse(body.contains(submittedPassword));
            assertFalse(logAppender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .anyMatch(message -> message.contains(submittedPassword)));
            for (ILoggingEvent event : logAppender.list) {
                if (event.getThrowableProxy() != null
                        && event.getThrowableProxy().getMessage() != null) {
                    assertFalse(event.getThrowableProxy().getMessage().contains(submittedPassword));
                }
            }
        } finally {
            handlerLogger.detachAppender(logAppender);
            logAppender.stop();
        }
    }

    @Test
    void validationFailureReturns400WithErrorsMap() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors.name").value("Name is required"));
    }

    @Test
    void responseStatusExceptionPreservesStatusAndReason() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(content().json("{\"status\":409,\"message\":\"Category already exists\"}"));
    }

    @Test
    void badRequestResponseStatusExceptionPreservesStockMovementMessages() throws Exception {
        mockMvc.perform(get("/test/bad-request/quantity"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Quantity must be greater than 0"));

        mockMvc.perform(get("/test/bad-request/stock"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Not enough stock"));
    }

    @Test
    void responseStatusExceptionWith5xxReturnsGenericMessageWithoutInternalDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/server-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred."))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains("internal sensitive detail"));
        assertFalse(body.contains("secret_constraint"));
        assertFalse(body.contains("ResponseStatusException"));
    }

    @Test
    void malformedJsonReturns400WithGenericMessageWithoutParserDetails() throws Exception {
        MvcResult result = mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"parser-secret-value\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains("parser-secret-value"));
        assertFalse(body.toLowerCase().contains("json"));
        assertFalse(body.contains("Exception"));
    }

    @Test
    void typeConversionFailureReturns400WithGenericMessageWithoutConversionDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/type-mismatch")
                        .param("count", "conversion-secret-value"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains("conversion-secret-value"));
        assertFalse(body.toLowerCase().contains("integer"));
        assertFalse(body.toLowerCase().contains("convert"));
        assertFalse(body.contains("MethodArgumentTypeMismatchException"));
    }

    @Test
    void missingRequestParameterReturns400WithGenericMessageWithoutParameterDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/type-mismatch"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains("count"));
        assertFalse(body.contains("MissingServletRequestParameterException"));
    }

    @Test
    void stockMovementServiceRejectsNonPositiveQuantityAsBadRequest() {
        ProductRepository productRepository = mock(ProductRepository.class);
        Product product = new Product();
        product.setQuantity(5);
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        StockMovementService service = new StockMovementService(
                mock(StockMovementRepository.class),
                productRepository
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.createMovement(1L, MovementType.IN, 0)
        );

        assertEquals(400, ex.getStatusCode().value());
        assertEquals("Quantity must be greater than 0", ex.getReason());
    }

    @Test
    void stockMovementServiceRejectsInsufficientStockAsBadRequest() {
        ProductRepository productRepository = mock(ProductRepository.class);
        Product product = new Product();
        product.setQuantity(2);
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        StockMovementService service = new StockMovementService(
                mock(StockMovementRepository.class),
                productRepository
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.createMovement(1L, MovementType.OUT, 3)
        );

        assertEquals(400, ex.getStatusCode().value());
        assertEquals("Not enough stock", ex.getReason());
    }

    @Test
    void dataIntegrityViolationReturns409WithoutInternalDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/data-integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Resource already exists or is still referenced"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains("SQL detail"));
        assertFalse(body.contains("secret_constraint"));
    }

    @Test
    void unhandledRuntimeExceptionReturns500WithoutInternalDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains("internal sensitive detail"));
    }

    @Test
    void successfulResponseShapeIsUnchanged() throws Exception {
        mockMvc.perform(get("/test/success"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"message\":\"ok\",\"value\":42}"));
    }

    @RestController
    @RequestMapping("/test")
    class TestController {

        @GetMapping("/not-found")
        Map<String, Object> notFound() {
            throw new ResourceNotFoundException("Product not found");
        }

        @PostMapping("/password")
        Map<String, Object> validatePassword(@RequestParam("password") String password) {
            PasswordPolicy.validate(password);
            return Map.of("valid", true);
        }

        @PostMapping("/validate")
        ValidationPayload validate(@Valid @RequestBody ValidationPayload payload) {
            return payload;
        }

        @GetMapping("/conflict")
        Map<String, Object> conflict() {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists");
        }

        @GetMapping("/bad-request/quantity")
        Map<String, Object> badRequestQuantity() {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Quantity must be greater than 0");
        }

        @GetMapping("/bad-request/stock")
        Map<String, Object> badRequestStock() {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not enough stock");
        }

        @GetMapping("/server-error")
        Map<String, Object> serverError() {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "internal sensitive detail: SQL state secret_constraint");
        }

        @GetMapping("/type-mismatch")
        Map<String, Object> typeMismatch(@RequestParam("count") Integer count) {
            return Map.of("count", count);
        }

        @GetMapping("/data-integrity")
        Map<String, Object> dataIntegrity() {
            throw new DataIntegrityViolationException(
                    "SQL detail: duplicate key value violates unique constraint secret_constraint");
        }

        @GetMapping("/unexpected")
        Map<String, Object> unexpected() {
            throw new RuntimeException("internal sensitive detail");
        }

        @GetMapping("/success")
        Map<String, Object> success() {
            return Map.of("message", "ok", "value", 42);
        }
    }

    static class ValidationPayload {

        @NotBlank(message = "Name is required")
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
