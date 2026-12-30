package com.ayman.inventorymanagementsystem.dto;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Calendar-date and time-zone metadata selected by the user for an export.
 *
 * <p>Query bounds remain responsible for filtering; this metadata only drives
 * the inclusive filename period and the exported headers.</p>
 */
public record ReportExportMetadata(
        LocalDate startDate,
        LocalDate endDate,
        ZoneId timeZone
) {
}
