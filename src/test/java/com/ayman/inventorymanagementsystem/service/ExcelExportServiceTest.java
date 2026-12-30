package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.dto.ReportExportMetadata;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class ExcelExportServiceTest {

    private static final ZoneId APPLICATION_ZONE =
            ZoneId.of("Africa/Casablanca");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-07-15T10:15:30Z"),
            APPLICATION_ZONE
    );

    private final ExcelExportService service =
            new ExcelExportService(APPLICATION_ZONE, FIXED_CLOCK);

    @Test
    void financialWorkbookUsesSelectedCalendarDatesTimezoneAndClock()
            throws Exception {

        byte[] workbookBytes = service.generateFinancialReport(
                financialReport(),
                new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-31"),
                        NEW_YORK
                )
        );

        try (XSSFWorkbook workbook = openWorkbook(workbookBytes)) {
            assertThat(cellText(workbook, "Financial Summary", 2, 1))
                    .isEqualTo("01/07/2026 (America/New_York)");
            assertThat(cellText(workbook, "Financial Summary", 3, 1))
                    .isEqualTo("31/07/2026 (America/New_York)");
            assertThat(cellText(workbook, "Data Quality", 7, 1))
                    .isEqualTo("01/07/2026 (America/New_York)");
            assertThat(cellText(workbook, "Data Quality", 8, 1))
                    .isEqualTo("31/07/2026 (America/New_York)");
            assertThat(cellText(workbook, "Data Quality", 9, 1))
                    .isEqualTo(
                            "15/07/2026 06:15:30 -04:00 "
                                    + "(America/New_York)"
                    );
        }
    }

    @Test
    void inventoryWorkbookFormatsSnapshotInUserTimezone() throws Exception {
        byte[] workbookBytes = service.generateInventoryValuationReport(
                inventoryValuation(),
                new ReportExportMetadata(
                        LocalDate.parse("2026-07-01"),
                        LocalDate.parse("2026-07-01"),
                        TOKYO
                )
        );

        try (XSSFWorkbook workbook = openWorkbook(workbookBytes)) {
            assertThat(cellText(workbook, "Inventory Summary", 2, 1))
                    .isEqualTo(
                            "01/07/2026 07:30:00 +09:00 (Asia/Tokyo)"
                    );
            assertThat(cellText(workbook, "Data Quality", 11, 1))
                    .isEqualTo(
                            "01/07/2026 07:30:00 +09:00 (Asia/Tokyo)"
                    );
        }
    }

    private XSSFWorkbook openWorkbook(byte[] bytes) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private String cellText(
            XSSFWorkbook workbook,
            String sheetName,
            int rowIndex,
            int columnIndex
    ) {
        return workbook.getSheet(sheetName)
                .getRow(rowIndex)
                .getCell(columnIndex)
                .getStringCellValue();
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
