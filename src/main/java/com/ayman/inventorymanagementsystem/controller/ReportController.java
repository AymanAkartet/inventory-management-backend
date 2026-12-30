package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.DetailedSalesReportResponse;
import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.dto.ReportExportMetadata;
import com.ayman.inventorymanagementsystem.service.ExcelExportService;
import com.ayman.inventorymanagementsystem.service.PdfExportService;
import com.ayman.inventorymanagementsystem.service.ReportDateParser;
import com.ayman.inventorymanagementsystem.service.ReportDateParser.ParsedReportDate;
import com.ayman.inventorymanagementsystem.service.ReportService;
import com.ayman.inventorymanagementsystem.service.TimeZoneValidator;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final String INVALID_EXPORT_METADATA_MESSAGE =
            "Invalid report export metadata.";

    private final ReportService reportService;
    private final PdfExportService pdfExportService;
    private final ExcelExportService excelExportService;
    private final ZoneId applicationZone;

    public ReportController(
            ReportService reportService,
            PdfExportService pdfExportService,
            ExcelExportService excelExportService,
            ZoneId applicationZone
    ) {
        this.reportService = reportService;
        this.pdfExportService = pdfExportService;
        this.excelExportService = excelExportService;
        this.applicationZone = applicationZone;
    }

    // =============================
    // Financial Report - JSON
    // =============================

    @GetMapping("/financial")
    public FinancialReportResponse getFinancialReport(
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate
    ) {

        ParsedReportDate start = parse(startDate);
        ParsedReportDate end = parse(endDate);

        return reportService.getFinancialReport(
                start.queryDateTime(),
                end.queryDateTime()
        );
    }

    // =============================
    // Financial Report - PDF Export
    // =============================

    @GetMapping("/financial/pdf")
    public ResponseEntity<byte[]> exportFinancialReportPdf(
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate,
            @RequestParam(
                    value = "calendarStartDate",
                    required = false
            ) String calendarStartDate,
            @RequestParam(
                    value = "calendarEndDate",
                    required = false
            ) String calendarEndDate,
            @RequestParam(
                    value = "timeZone",
                    required = false
            ) String timeZone
    ) throws IOException {

        ParsedReportDate start = parse(startDate);
        ParsedReportDate end = parse(endDate);
        ReportExportMetadata metadata = financialExportMetadata(
                start,
                end,
                calendarStartDate,
                calendarEndDate,
                timeZone
        );

        FinancialReportResponse report =
                reportService.getFinancialReport(
                        start.queryDateTime(),
                        end.queryDateTime()
                );

        byte[] pdfContent =
                pdfExportService.generateFinancialReport(report, metadata);

        String fileName =
                "financial-report-"
                        + metadata.startDate()
                        + "-until-"
                        + metadata.endDate()
                        + ".pdf";

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\""
                )
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentLength(pdfContent.length)
                .body(pdfContent);
    }

    // =============================
    // Financial Report - Excel Export
    // =============================

    @GetMapping("/financial/excel")
    public ResponseEntity<byte[]> exportFinancialReportExcel(
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate,
            @RequestParam(
                    value = "calendarStartDate",
                    required = false
            ) String calendarStartDate,
            @RequestParam(
                    value = "calendarEndDate",
                    required = false
            ) String calendarEndDate,
            @RequestParam(
                    value = "timeZone",
                    required = false
            ) String timeZone
    ) throws IOException {

        ParsedReportDate start = parse(startDate);
        ParsedReportDate end = parse(endDate);
        ReportExportMetadata metadata = financialExportMetadata(
                start,
                end,
                calendarStartDate,
                calendarEndDate,
                timeZone
        );

        FinancialReportResponse report =
                reportService.getFinancialReport(
                        start.queryDateTime(),
                        end.queryDateTime()
                );

        byte[] excelContent =
                excelExportService.generateFinancialReport(report, metadata);

        String fileName =
                "financial-report-"
                        + metadata.startDate()
                        + "-until-"
                        + metadata.endDate()
                        + ".xlsx";

        MediaType excelMediaType =
                MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument"
                                + ".spreadsheetml.sheet"
                );

        return ResponseEntity.ok()
                .contentType(excelMediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\""
                )
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentLength(excelContent.length)
                .body(excelContent);
    }

    // =============================
    // Inventory Valuation Report
    // =============================

    @GetMapping("/inventory-valuation")
    public InventoryValuationResponse getInventoryValuationReport() {
        return reportService.getInventoryValuationReport();
    }

    // =============================
    // Inventory Valuation - PDF Export
    // =============================

    @GetMapping("/inventory-valuation/pdf")
    public ResponseEntity<byte[]> exportInventoryValuationPdf(
            @RequestParam(
                    value = "calendarDate",
                    required = false
            ) String calendarDate,
            @RequestParam(
                    value = "timeZone",
                    required = false
            ) String timeZone
    ) throws IOException {

        InventoryValuationResponse report =
                reportService.getInventoryValuationReport();
        ReportExportMetadata metadata = inventoryExportMetadata(
                report,
                calendarDate,
                timeZone
        );

        byte[] pdfContent =
                pdfExportService.generateInventoryValuationReport(
                        report,
                        metadata
                );

        String fileName =
                "inventory-valuation-"
                        + metadata.startDate()
                        + ".pdf";

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\""
                )
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentLength(pdfContent.length)
                .body(pdfContent);
    }

    // =============================
    // Inventory Valuation - Excel Export
    // =============================

    @GetMapping("/inventory-valuation/excel")
    public ResponseEntity<byte[]> exportInventoryValuationExcel(
            @RequestParam(
                    value = "calendarDate",
                    required = false
            ) String calendarDate,
            @RequestParam(
                    value = "timeZone",
                    required = false
            ) String timeZone
    ) throws IOException {

        InventoryValuationResponse report =
                reportService.getInventoryValuationReport();
        ReportExportMetadata metadata = inventoryExportMetadata(
                report,
                calendarDate,
                timeZone
        );

        byte[] excelContent =
                excelExportService.generateInventoryValuationReport(
                        report,
                        metadata
                );

        String fileName =
                "inventory-valuation-"
                        + metadata.startDate()
                        + ".xlsx";

        MediaType excelMediaType =
                MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument"
                                + ".spreadsheetml.sheet"
                );

        return ResponseEntity.ok()
                .contentType(excelMediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\""
                )
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentLength(excelContent.length)
                .body(excelContent);
    }

    // ==========================================
    // DETAILED SALES REPORT
    // ==========================================

    @GetMapping("/detailed-sales")
    public DetailedSalesReportResponse getDetailedSalesReport(
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate
    ) {
        ParsedReportDate start = parse(startDate);
        ParsedReportDate end = parse(endDate);

        return reportService.getDetailedSalesReport(
                start.queryDateTime(),
                end.queryDateTime()
        );
    }

    private ReportExportMetadata financialExportMetadata(
            ParsedReportDate start,
            ParsedReportDate end,
            String calendarStartDate,
            String calendarEndDate,
            String timeZone
    ) {
        LocalDate fallbackEnd = end.startsAtDayBoundary()
                ? end.calendarDate().minusDays(1)
                : end.calendarDate();
        LocalDate selectedStart = parseOptionalCalendarDate(
                calendarStartDate,
                start.calendarDate()
        );
        LocalDate selectedEnd = parseOptionalCalendarDate(
                calendarEndDate,
                fallbackEnd
        );

        if (selectedStart.isAfter(selectedEnd)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date must not be after end date."
            );
        }

        return new ReportExportMetadata(
                selectedStart,
                selectedEnd,
                parseOptionalTimeZone(timeZone)
        );
    }

    private ReportExportMetadata inventoryExportMetadata(
            InventoryValuationResponse report,
            String calendarDate,
            String timeZone
    ) {
        LocalDate fallbackDate = report.getGeneratedAt().toLocalDate();
        LocalDate selectedDate = parseOptionalCalendarDate(
                calendarDate,
                fallbackDate
        );

        return new ReportExportMetadata(
                selectedDate,
                selectedDate,
                parseOptionalTimeZone(timeZone)
        );
    }

    private LocalDate parseOptionalCalendarDate(
            String rawValue,
            LocalDate fallback
    ) {
        if (rawValue == null || rawValue.isBlank()) {
            return fallback;
        }

        try {
            return LocalDate.parse(
                    rawValue.strip(),
                    DateTimeFormatter.ISO_LOCAL_DATE
            );
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    INVALID_EXPORT_METADATA_MESSAGE
            );
        }
    }

    private ZoneId parseOptionalTimeZone(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return applicationZone;
        }

        String normalized = rawValue.strip();
        if (!TimeZoneValidator.isValid(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    TimeZoneValidator.INVALID_TIME_ZONE_MESSAGE
            );
        }

        return ZoneId.of(normalized);
    }

    private ParsedReportDate parse(String rawValue) {
        return ReportDateParser.parse(rawValue, applicationZone);
    }
}
