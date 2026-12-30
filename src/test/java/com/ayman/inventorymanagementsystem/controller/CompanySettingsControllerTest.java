package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.CompanyLanguageRequest;
import com.ayman.inventorymanagementsystem.dto.CompanyLanguageResponse;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.service.CompanySettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CompanySettingsControllerTest {

    private CompanySettingsService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(CompanySettingsService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new CompanySettingsController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getCompanyLanguageReturnsOnlyLanguageAndDirection() throws Exception {
        when(service.getCompanyLanguage())
                .thenReturn(CompanyLanguageResponse.from(Language.TR));

        MvcResult result = mockMvc.perform(
                        get("/api/settings/company/language")
                                .header("X-User-Id", "999")
                                .param("id", "999")
                                .param("userId", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("TR"))
                .andExpect(jsonPath("$.direction").value("ltr"))
                .andReturn();

        Map<String, Object> response = readMap(
                result.getResponse().getContentAsString()
        );

        assertThat(response).containsOnlyKeys("language", "direction");
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("999", "userId", "id\"");
        verify(service).getCompanyLanguage();
        verify(service, never()).updateCompanyLanguage(any());
    }

    @Test
    void updateCompanyLanguageBindsOnlyAllowlistedLanguageField()
            throws Exception {

        when(service.updateCompanyLanguage(any(CompanyLanguageRequest.class)))
                .thenReturn(CompanyLanguageResponse.from(Language.AR));

        MvcResult result = mockMvc.perform(
                        put("/api/settings/company/language")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-User-Id", "999")
                                .content("""
                                        {
                                          "language": "AR",
                                          "id": 999,
                                          "rowId": 999,
                                          "userId": 999,
                                          "username": "attacker",
                                          "role": "VIEWER",
                                          "enabled": false,
                                          "direction": "ltr",
                                          "timeZone": "UTC"
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("AR"))
                .andExpect(jsonPath("$.direction").value("rtl"))
                .andReturn();

        ArgumentCaptor<CompanyLanguageRequest> requestCaptor =
                ArgumentCaptor.forClass(CompanyLanguageRequest.class);
        verify(service).updateCompanyLanguage(requestCaptor.capture());
        CompanyLanguageRequest captured = requestCaptor.getValue();
        assertThat(captured).isEqualTo(new CompanyLanguageRequest(Language.AR));

        Map<String, Object> response = readMap(
                result.getResponse().getContentAsString()
        );
        assertThat(response).containsOnlyKeys("language", "direction");
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(
                        "999",
                        "attacker",
                        "userId",
                        "rowId",
                        "username",
                        "enabled",
                        "timeZone"
                );
    }

    @Test
    void invalidCompanyLanguageRequestsReturnSafe400WithoutService()
            throws Exception {

        List<String> invalidBodies = List.of(
                "{\"language\":\"DE\"}",
                "{\"language\":\"en\"}",
                "{\"language\":\"En\"}",
                "{\"language\":\" EN \"}",
                "{}",
                "{\"language\":null}",
                "{\"language\":\"\"}",
                "{\"language\":123}",
                "{\"language\":1.5}",
                "{\"language\":true}",
                "{\"language\":false}",
                "{\"language\":[]}",
                "{\"language\":{}}",
                "not-json"
        );

        for (String body : invalidBodies) {
            mockMvc.perform(put("/api/settings/company/language")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }

        verifyNoInteractions(service);
    }

    @Test
    void numericAndStringifiedNumericLanguagesReturnSafe400WithoutService()
            throws Exception {

        List<String> numericBodies = List.of(
                "{\"language\":0}",
                "{\"language\":1}",
                "{\"language\":2}",
                "{\"language\":3}",
                "{\"language\":\"0\"}",
                "{\"language\":\"1\"}",
                "{\"language\":\"2\"}",
                "{\"language\":\"3\"}"
        );

        for (String body : numericBodies) {
            mockMvc.perform(put("/api/settings/company/language")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().json(
                            "{\"status\":400,\"message\":\"Invalid request\"}",
                            JsonCompareMode.STRICT
                    ));
        }

        verifyNoInteractions(service);
    }

    @Test
    void missingCompanyLanguageReturnsControlled500() throws Exception {
        ResponseStatusException configurationError =
                new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Company default language is not configured"
                );
        when(service.getCompanyLanguage()).thenThrow(configurationError);
        when(service.updateCompanyLanguage(any(CompanyLanguageRequest.class)))
                .thenThrow(configurationError);

        String expectedBody =
                "{\"status\":500,\"message\":\"An unexpected error occurred.\"}";

        mockMvc.perform(get("/api/settings/company/language"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json(
                        expectedBody,
                        JsonCompareMode.STRICT
                ));

        mockMvc.perform(put("/api/settings/company/language")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"EN\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json(
                        expectedBody,
                        JsonCompareMode.STRICT
                ));
    }

    @Test
    void controllerExposesExactlyTwoCompanyLanguageMappingsWithoutRowIdInput()
            throws Exception {

        assertThat(CompanySettingsController.class
                .getAnnotation(RequestMapping.class).value())
                .containsExactly("/api/settings/company");

        List<Method> mappingMethods = Arrays.stream(
                        CompanySettingsController.class.getDeclaredMethods()
                )
                .filter(method -> method.isAnnotationPresent(GetMapping.class)
                        || method.isAnnotationPresent(PutMapping.class))
                .toList();

        assertThat(mappingMethods).hasSize(2);

        Set<String> mappings = mappingMethods.stream()
                .map(method -> {
                    if (method.isAnnotationPresent(GetMapping.class)) {
                        return "GET " + method.getAnnotation(GetMapping.class)
                                .value()[0];
                    }
                    return "PUT " + method.getAnnotation(PutMapping.class)
                            .value()[0];
                })
                .collect(Collectors.toSet());

        assertThat(mappings).containsExactlyInAnyOrder(
                "GET /language",
                "PUT /language"
        );

        for (Method method : mappingMethods) {
            for (Parameter parameter : method.getParameters()) {
                assertThat(parameter.isAnnotationPresent(PathVariable.class))
                        .isFalse();
                assertThat(parameter.isAnnotationPresent(RequestParam.class))
                        .isFalse();
                assertThat(parameter.isAnnotationPresent(RequestHeader.class))
                        .isFalse();
                if (parameter.isAnnotationPresent(RequestBody.class)) {
                    assertThat(parameter.getType())
                            .isEqualTo(CompanyLanguageRequest.class);
                }
            }
        }

        Set<String> requestFields = Arrays.stream(
                        CompanyLanguageRequest.class.getRecordComponents()
                )
                .map(component -> component.getName())
                .collect(Collectors.toSet());
        assertThat(requestFields).containsExactly("language");

        Set<String> responseFields = Arrays.stream(
                        CompanyLanguageResponse.class.getRecordComponents()
                )
                .map(component -> component.getName())
                .collect(Collectors.toSet());
        assertThat(responseFields).containsExactlyInAnyOrder(
                "language",
                "direction"
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readMap(String json) {
        return new ObjectMapper().readValue(json, Map.class);
    }
}
