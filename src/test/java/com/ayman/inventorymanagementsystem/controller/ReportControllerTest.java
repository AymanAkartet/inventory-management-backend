package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.dto.ReportExportMetadata;
import com.ayman.inventorymanagementsystem.service.ExcelExportService;
import com.ayman.inventorymanagementsystem.service.PdfExportService;
import com.ayman.inventorymanagementsystem.service.ReportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportControllerTest {

    private static final ZoneId CASABLANCA =
            ZoneId.of("Africa/Casablanca");

    private ReportService reportService;
    private PdfExportService pdfExportService;
    private ExcelExportService excelExportService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reportService = mock(ReportService.class);
        pdfExportService = mock(PdfExportService.class);
        excelExportService = mock(ExcelExportService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ReportController(
                        reportService,
                        pdfExportService,
                        excelExportService,
                        CASABLANCA
                ))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void financialEndpointConvertsOffsetAwareBoundsToApplicationZone()
            throws Exception {

        when(reportService.getFinancialReport(any(), any()))
                .thenReturn(financialReport());

        mockMvc.perform(get("/api/reports/financial")
                        .param("startDate", "2026-07-01T00:00:00+03:00")
                        .param("endDate", "2026-08-01T00:00:00+03:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSales").value(2));

        verify(reportService).getFinancialReport(
                LocalDateTime.parse("2026-06-30T22:00:00"),
                LocalDateTime.parse("2026-07-31T22:00:00")
        );
    }

    @Test
    void financialEndpointAcceptsDateOnlyAndZuluBounds() throws Exception {
        when(reportService.getFinancialReport(any(), any()))
                .thenReturn(financialReport());

        mockMvc.perform(get("/api/reports/financial")
                        .param("startDate", "2026-07-01")
                        .param("endDate", "2026-07-02T00:00:00Z"))
                .andExpect(status().isOk());

        verify(reportService).getFinancialReport(
                LocalDateTime.parse("2026-07-01T00:00:00"),
                LocalDateTime.parse("2026-07-02T01:00:00")
        );
    }

    @Test
    void financialPdfFilenameUsesInclusiveRequestCalendarDates()
            throws Exception {
        when(reportService.getFinancialReport(any(), any()))
                .thenReturn(financialReport());
        when(pdfExportService.generateFinancialReport(any(), any()))
                .thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/reports/financial/pdf")
                        .param("startDate", "2026-07-01T00:00:00+03:00")
                        .param("endDate", "2026-08-01T00:00:00+03:00"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        containsString(
                                "financial-report-2026-07-01-until-2026-07-31.pdf"
                        )
                ));

        verify(reportService).getFinancialReport(
                LocalDateTime.parse("2026-06-30T22:00:00"),
                LocalDateTime.parse("2026-07-31T22:00:00")
        );

        ArgumentCaptor<ReportExportMetadata> metadataCaptor =
                ArgumentCaptor.forClass(ReportExportMetadata.class);
        verify(pdfExportService).generateFinancialReport(
                any(FinancialReportResponse.class),
                metadataCaptor.capture()
        );
        assertThat(metadataCaptor.getValue())
                .isEqualTo(new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-31"),
                        CASABLANCA
                ));
    }

    @Test
    void financialExcelFilenameUsesInclusiveDateOnlyCalendarDates()
            throws Exception {
        when(reportService.getFinancialReport(any(), any()))
                .thenReturn(financialReport());
        when(excelExportService.generateFinancialReport(any(), any()))
                .thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/reports/financial/excel")
                        .param("startDate", "2026-07-01")
                        .param("endDate", "2026-08-01"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        containsString(
                                "financial-report-2026-07-01-until-2026-07-31.xlsx"
                        )
                ));

        ArgumentCaptor<ReportExportMetadata> metadataCaptor =
                ArgumentCaptor.forClass(ReportExportMetadata.class);
        verify(excelExportService).generateFinancialReport(
                any(FinancialReportResponse.class),
                metadataCaptor.capture()
        );
        assertThat(metadataCaptor.getValue())
                .isEqualTo(new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-31"),
                        CASABLANCA
                ));
    }

    @Test
    void financialExportUsesUserCalendarDatesAndTimezoneMetadata()
            throws Exception {
        when(reportService.getFinancialReport(any(), any()))
                .thenReturn(financialReport());
        when(pdfExportService.generateFinancialReport(any(), any()))
                .thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/reports/financial/pdf")
                        .param(
                                "startDate",
                                "2026-07-01T00:00:00-04:00"
                        )
                        .param(
                                "endDate",
                                "2026-08-01T00:00:00-04:00"
                        )
                        .param("calendarStartDate", "2026-07-01")
                        .param("calendarEndDate", "2026-07-31")
                        .param("timeZone", "America/New_York"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        containsString(
                                "financial-report-2026-07-01-until-2026-07-31.pdf"
                        )
                ));

        // Filtering still uses exclusive-end query bounds converted to the
        // application zone; only filename/header metadata uses the user's
        // selected calendar dates and timezone.
        verify(reportService).getFinancialReport(
                LocalDateTime.parse("2026-07-01T05:00:00"),
                LocalDateTime.parse("2026-08-01T05:00:00")
        );

        ArgumentCaptor<ReportExportMetadata> metadataCaptor =
                ArgumentCaptor.forClass(ReportExportMetadata.class);
        verify(pdfExportService).generateFinancialReport(
                any(FinancialReportResponse.class),
                metadataCaptor.capture()
        );
        assertThat(metadataCaptor.getValue())
                .isEqualTo(new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-31"),
                        ZoneId.of("America/New_York")
                ));
    }

    @Test
    void financialExportMatchesInclusiveDatesAcrossBeirutDstGap()
            throws Exception {
        when(reportService.getFinancialReport(any(), any()))
                .thenReturn(financialReport());
        when(pdfExportService.generateFinancialReport(any(), any()))
                .thenReturn(new byte[]{1, 2, 3});

        // In Asia/Beirut, 2026-03-29 starts at 01:00+03:00 because local
        // midnight is skipped by the spring-forward transition. The exclusive
        // end bound is still the next day's midnight, while the exported
        // inclusive period must remain 2026-03-29..2026-03-29.
        mockMvc.perform(get("/api/reports/financial/pdf")
                        .param(
                                "startDate",
                                "2026-03-29T01:00:00+03:00"
                        )
                        .param(
                                "endDate",
                                "2026-03-30T00:00:00+03:00"
                        )
                        .param("calendarStartDate", "2026-03-29")
                        .param("calendarEndDate", "2026-03-29")
                        .param("timeZone", "Asia/Beirut"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        containsString(
                                "financial-report-2026-03-29-until-2026-03-29.pdf"
                        )
                ));

        ArgumentCaptor<ReportExportMetadata> metadataCaptor =
                ArgumentCaptor.forClass(ReportExportMetadata.class);
        verify(pdfExportService).generateFinancialReport(
                any(FinancialReportResponse.class),
                metadataCaptor.capture()
        );
        assertThat(metadataCaptor.getValue())
                .isEqualTo(new ReportExportMetadata(
                        LocalDate.parse("2026-03-29"),
                        LocalDate.parse("2026-03-29"),
                        ZoneId.of("Asia/Beirut")
                ));
    }

    @Test
    void financialExportRejectsInvalidTimezoneMetadataWithoutQuerying()
            throws Exception {
        mockMvc.perform(get("/api/reports/financial/pdf")
                        .param("startDate", "2026-07-01")
                        .param("endDate", "2026-08-01")
                        .param("timeZone", "GMT+3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Invalid time zone"
                ));

        verifyNoInteractions(
                reportService,
                pdfExportService,
                excelExportService
        );
    }

    @Test
    void inventoryExportFilenameUsesSelectedCalendarDateAndTimezone()
            throws Exception {
        InventoryValuationResponse report = inventoryValuation();
        when(reportService.getInventoryValuationReport())
                .thenReturn(report);
        when(pdfExportService.generateInventoryValuationReport(any(), any()))
                .thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/reports/inventory-valuation/pdf")
                        .param("calendarDate", "2026-07-01")
                        .param("timeZone", "Africa/Casablanca"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        containsString(
                                "inventory-valuation-2026-07-01.pdf"
                        )
                ));

        ArgumentCaptor<ReportExportMetadata> metadataCaptor =
                ArgumentCaptor.forClass(ReportExportMetadata.class);
        verify(pdfExportService).generateInventoryValuationReport(
                eq(report),
                metadataCaptor.capture()
        );
        assertThat(metadataCaptor.getValue())
                .isEqualTo(new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-01"),
                        CASABLANCA
                ));
    }

    @Test
    void inventoryExcelExportFilenameUsesSelectedCalendarDateAndTimezone()
            throws Exception {
        InventoryValuationResponse report = inventoryValuation();
        when(reportService.getInventoryValuationReport())
                .thenReturn(report);
        when(excelExportService.generateInventoryValuationReport(any(), any()))
                .thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/reports/inventory-valuation/excel")
                        .param("calendarDate", "2026-07-01")
                        .param("timeZone", "Asia/Tokyo"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        containsString(
                                "inventory-valuation-2026-07-01.xlsx"
                        )
                ));

        ArgumentCaptor<ReportExportMetadata> metadataCaptor =
                ArgumentCaptor.forClass(ReportExportMetadata.class);
        verify(excelExportService).generateInventoryValuationReport(
                eq(report),
                metadataCaptor.capture()
        );
        assertThat(metadataCaptor.getValue())
                .isEqualTo(new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-01"),
                        ZoneId.of("Asia/Tokyo")
                ));
    }

    @Test
    void invalidReportDateReturnsBadRequestWithoutCallingService()
            throws Exception {
        mockMvc.perform(get("/api/reports/financial")
                        .param("startDate", "not-a-date")
                        .param("endDate", "2026-08-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Invalid report date. Use an ISO-8601 date or "
                                + "date-time with offset."
                ));
    }

    private FinancialReportResponse financialReport() {
        return new FinancialReportResponse(
                LocalDateTime.parse("2026-06-30T22:00:00"),
                LocalDateTime.parse("2026-07-31T22:00:00"),
                BigDecimal.TEN,
                BigDecimal.ONE,
                BigDecimal.ONE,
                BigDecimal.valueOf(9),
                BigDecimal.valueOf(90),
                BigDecimal.valueOf(5),
                2,
                3,
                0,
                0,
                true
        );
    }

    private InventoryValuationResponse inventoryValuation() {
        return new InventoryValuationResponse(
                LocalDateTime.parse("2026-06-30T23:30:00"),
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.ONE,
                BigDecimal.valueOf(10),
                4,
                2,
                2,
                0,
                0,
                0,
                0,
                true,
                true,
                true
        );
    }
}
