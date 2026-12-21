package com.bluemoon.service;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FeeRateTest {
    private final AppUser accountant = new AppUser(2, "le.thu.ngan", "Kế toán", Role.ACCOUNTANT);

    @Test
    void providerBillCodesCannotBeClaimedByCustomFeesOrCampaigns() {
        var fees = new FeeService(null);
        var firstDay = LocalDate.of(2026, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> fees.create(accountant, " utility_water ", "Water fee",
                CalculationBasis.FIXED, BigDecimal.TEN, firstDay));
        assertThrows(IllegalArgumentException.class, () -> fees.createContributionCampaign(accountant,
                "UTILITY_INTERNET", "Internet fund", firstDay, firstDay.plusMonths(1)));
    }

    @Test
    void rateInputAcceptsEitherDecimalSeparatorWithoutGrouping() {
        var rate = new BigDecimal("10000.25");
        assertEquals(rate, FeeService.parseRate(" 10000,25 "));
        assertEquals(rate, FeeService.parseRate("10000.25"));
        for (String invalid : new String[]{"10.000", "10,000", "10.000,25", "10,000.25", "1e4", ""}) {
            assertThrows(IllegalArgumentException.class, () -> FeeService.parseRate(invalid), invalid);
        }
    }

    @Test
    void ratesMustFitTheStoredUnitPrice() {
        var fees = new FeeService(null);
        var date = LocalDate.of(2026, 1, 1);
        var overflow = new BigDecimal("10000000000000");
        assertThrows(IllegalArgumentException.class, () -> fees.addRate(accountant, 1, overflow, date));
        assertThrows(IllegalArgumentException.class, () -> fees.create(accountant, "HIGH", "QA rate",
                CalculationBasis.FIXED, overflow, date));
    }

    @Test
    void zeroRatePassesValidationButNegativeRateDoesNot() {
        var fees = new FeeService(null);
        LocalDate firstDay = LocalDate.of(2026, 1, 1);
        // A zero rate is valid and reaches the null repository; a negative one is rejected first.
        assertThrows(NullPointerException.class, () -> fees.create(accountant, "ZERO", "Phí không thu", true,
                CalculationBasis.FIXED, BigDecimal.ZERO, firstDay));
        assertThrows(NullPointerException.class, () -> fees.addRate(accountant, 1, BigDecimal.ZERO, firstDay));
        assertThrows(IllegalArgumentException.class, () -> fees.create(accountant, "NEG", "Phí âm", true,
                CalculationBasis.FIXED, new BigDecimal("-1"), firstDay));
        assertThrows(IllegalArgumentException.class, () -> fees.addRate(accountant, 1, new BigDecimal("-1"), firstDay));
    }
}
