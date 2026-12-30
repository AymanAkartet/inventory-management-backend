package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.dto.ReportExportMetadata;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class PdfExportServiceTest {

    private static final ZoneId APPLICATION_ZONE =
            ZoneId.of("Africa/Casablanca");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-07-15T10:15:30Z"),
            APPLICATION_ZONE
    );

    private final PdfExportService service =
            new PdfExportService(APPLICATION_ZONE, FIXED_CLOCK);

    @Test
    void financialPdfUsesSelectedCalendarDatesTimezoneAndInjectedClock()
            throws Exception {

        byte[] pdf = service.generateFinancialReport(
                financialReport(),
                new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-31"),
                        NEW_YORK
                )
        );

        String text = extractText(pdf);

        assertThat(text)
                .contains("From: 01/07/2026 (America/New_York)")
                .contains("Until: 31/07/2026 (America/New_York)")
                .contains(
                        "Generated: 15/07/2026 06:15:30 -04:00 "
                                + "(America/New_York)"
                );
        // The report's exclusive end query bound is August 1 in the
        // application zone, but the header must use the inclusive user date.
        assertThat(text).doesNotContain("Until: 01/08/2026");
    }

    @Test
    void inventoryPdfFormatsSnapshotInUserTimezoneUsingInjectedClock()
            throws Exception {

        byte[] pdf = service.generateInventoryValuationReport(
                inventoryValuation(),
                new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-01"),
                        TOKYO
                )
        );

        String text = extractText(pdf);

        assertThat(text).contains(
                "Snapshot: 01/07/2026 07:30:00 +09:00 (Asia/Tokyo)"
        );
    }

    private String extractText(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }

    private FinancialReportResponse financialReport() {
        return new FinancialReportResponse(
                LocalDateTime.parse("2026-07-01T00:00:00"),
                LocalDateTime.parse("2026-08-01T00:00:00"),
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
