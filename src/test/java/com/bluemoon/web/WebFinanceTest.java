package com.bluemoon.web;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.MonthlyFinanceReport;
import com.bluemoon.service.CollectionService;
import com.bluemoon.ui.MonthlyReportExporter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static java.math.BigDecimal.*;
import static org.junit.jupiter.api.Assertions.*;

class WebFinanceTest {
    @Test
    void unassignedResidentCannotPageThroughOtherHouseholds() throws Exception {
        var service = new CollectionService(null);
        var resident = new AppUser(1, "resident", "QA", Role.RESIDENT);
        assertThrows(SecurityException.class, () -> service.chargePage(null, null, "", 0, 25));
        var page = service.chargePage(resident, null, "", 0, 25);
        assertEquals(0, page.total());
        assertTrue(page.rows().isEmpty());
    }

    @Test
    void annualDownloadLabelsUnsignedCopiesAndIncludesSelectedYear() throws Exception {
        var report = new MonthlyFinanceReport(TEN, ONE, ZERO, TEN, TEN);
        var lines = List.of(new MonthlyReportExporter.AnnualLine(YearMonth.of(2025, 3), report));
        try (var pdf = Loader.loadPDF(MonthlyReportExporter.annualPdf(2025, lines, null))) {
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("03/2025"));
            assertTrue(text.contains("chưa ký số"));
            assertTrue(pdf.getSignatureDictionaries().isEmpty());
        }
    }
}
