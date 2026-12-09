package ru.team3.rent;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static ru.team3.rent.Domain.*;

class DomainTest {
    @Test void mainScenario() {
        State s=seed(); Contract c=importSample(s);
        assertFalse(reminder(s,c)); assertNull(c.reviewDate);
        schedule(s,c,c.suggestedDate); assertTrue(reminder(s,c)); assertEquals(6,days(s,c));
        assertTrue(needRevenue(s,c)); assertTrue(needUtilities(s,c)); assertTrue(needRent(s,c));
        assertThrows(IllegalArgumentException.class,()->submit(s,c,fullSamplePayment(null)));
        submit(s,c,fullSamplePayment(money("3450000")));
        assertEquals(money("162000"),c.indexedRent); assertEquals(money("170100"),c.proposedRent);
        assertNull(latestReview(c)); assertTrue(c.draft.contains("170100.00"));
        assertEquals(money("150000"),c.baseRent);
        saveDraft(s,c,c.draft+"\nПроверено.",false); assertNull(latestReview(c));
        saveDraft(s,c,c.draft,true); assertEquals(money("170100"),latestReview(c).rate()); assertFalse(reminder(s,c));
        assertThrows(IllegalArgumentException.class,()->saveDraft(s,c,c.draft,true));
    }
    @Test void exactThresholdAndBelow() {
        for (String value:new String[]{"3000000","2999999.99"})
            assertEquals(money("162000"),calculate(money("150000"),money("8"),money("5"),money("3000000"),money(value)).newRent());
        assertEquals(money("170100"),calculate(money("150000"),money("8"),money("5"),money("3000000"),money("3000000.01")).newRent());
    }
    @Test void reminderAndPayments() {
        State s=seed();Contract c=importSample(s);schedule(s,c,LocalDate.of(2026,12,30));assertFalse(reminder(s,c));
        s.today=LocalDate.of(2026,12,16);assertTrue(reminder(s,c));
        Contract b=find(s,"03");s.today=LocalDate.of(2027,1,1);assertTrue(needUtilities(s,b));assertFalse(reminder(s,b));
        updatePayments(s,b,new Inputs(null,null,money("8000"),money("0"),null,null));assertFalse(needUtilities(s,b));
        assertEquals(UNPAID,paymentSummary(currentUtilitiesPayment(s,b)).status());
    }
    @Test void adjustmentAndValidation() {
        State s=seed();Contract c=importSample(s);schedule(s,c,c.suggestedDate);
        assertThrows(IllegalArgumentException.class,()->importSample(s));
        assertThrows(IllegalArgumentException.class,()->submit(s,c,fullSamplePayment(money("-1"))));
        submit(s,c,fullSamplePayment(money("3450000")));
        adjust(s,c,money("169000"),"Согласованная ставка");assertTrue(c.draft.contains("169000.00"));assertNull(latestReview(c));
        schedule(s,c,LocalDate.of(2026,12,20));assertNull(c.draft);
    }
    @Test void editedTermsAreUsedInTheDraft() {
        State s = seed();
        Contract c = importSample(s);
        schedule(s, c, c.suggestedDate);
        submit(s, c, fullSamplePayment(money("3450000")));
        updateTerms(s, c, new Terms(money("150000"), money("6"), money("5"), money("3000000")));
        assertEquals(money("166950"), c.proposedRent);
        assertTrue(c.draft.contains("166950.00"));
        s.today = s.today.plusDays(31);
        updateTerms(s, c, new Terms(money("150000"), money("7"), money("5"), money("3000000")));
        assertNull(c.draft);
    }
    @Test void approvalStartsAnIndependentAnnualReview() {
        State s = seed();
        Contract c = importSample(s);
        schedule(s, c, c.suggestedDate);
        submit(s, c, fullSamplePayment(money("3450000")));
        saveDraft(s, c, c.draft, true);
        assertEquals(LocalDate.of(2027, 12, 15), c.reviewDate);
        assertEquals(money("150000"), effectiveRent(s, c));
        assertThrows(IllegalArgumentException.class, () -> schedule(s, c, c.suggestedDate));
        s.today = c.reviewDate.minusDays(NOTICE_DAYS + 1);
        assertFalse(reminder(s, c));
        s.today = s.today.plusDays(1);
        assertTrue(reminder(s, c));
        assertEquals(money("170100"), effectiveRent(s, c));
        submit(s, c, new Inputs(money("3000000"), money("170100"), money("10000"), money("10000"), null, null));
        assertEquals(money("170100"), c.oldRent);
        assertEquals(money("183708"), c.proposedRent);
        saveDraft(s, c, c.draft, true);
        assertEquals(2, c.completedReviews.size());
        assertEquals(money("170100"), effectiveRent(s, c));
        s.today = LocalDate.of(2027, 12, 15);
        assertEquals(money("183708"), effectiveRent(s, c));
    }
    @Test void partialPaymentsAreSavedAgainstTheMonthAndRate() {
        State s = seed();
        Contract c = importSample(s);
        s.today = LocalDate.of(2027, 1, 2);
        updateTerms(s, c, new Terms(money("98000"), money("8"), money("5"), money("3000000")));
        assertEquals(money("98000"), currentRentPayment(s,c).accrued());
        assertNull(currentRentPayment(s,c).paid());
        assertThrows(IllegalArgumentException.class, () -> updatePayments(s, c,
                new Inputs(null, money("12000"), null, null, "2026-12", money("98000"))));
        assertThrows(IllegalArgumentException.class, () -> updatePayments(s, c,
                new Inputs(null, money("98000.01"), null, null, "2027-01", money("98000"))));
        assertThrows(IllegalArgumentException.class, () -> updatePayments(s, c,
                new Inputs(null, money("12000"), money("4000"), money("4000.01"), "2027-01", money("98000"))));
        assertNull(currentRentPayment(s,c).paid());

        updatePayments(s, c, new Inputs(null, money("12000"), money("4000.10"), money("599.99"), "2027-01", money("98000")));
        assertEquals(PARTIAL, paymentSummary(currentRentPayment(s,c)).status());
        assertEquals(money("86000"), paymentSummary(currentRentPayment(s,c)).balance());
        assertEquals(money("3400.11"), paymentSummary(currentUtilitiesPayment(s,c)).balance());

        updateTerms(s, c, new Terms(money("99000"), money("8"), money("5"), money("3000000")));
        assertEquals(money("98000"), currentRentPayment(s,c).accrued());
        assertFalse(rentOverdue(s,c));
        s.today = s.today.plusDays(4);
        assertTrue(rentOverdue(s,c));
        s.today = LocalDate.of(2027, 2, 1);
        assertEquals(money("99000"), currentRentPayment(s,c).accrued());
        assertNull(currentRentPayment(s,c).paid());
        assertEquals(money("12000"), c.paymentsByMonth.get("2027-01").rent().paid());
    }

    private Inputs fullSamplePayment(java.math.BigDecimal revenue) {
        return new Inputs(revenue, money("150000"), money("10000"), money("10000"), null, null);
    }

    @Test void feeUsesDailyBalances(){
        State s=seed(); Contract c=importSample(s);
        updatePayments(s,c,new Inputs(null,null,money("20000"),money("12000"),null,null));
        assertEquals(money("32"),charges(s,c).get(1).fee());
        s.today=s.today.plusDays(1);
        updatePayments(s,c,new Inputs(null,null,money("20000"),money("16000"),null,null));
        s.today=s.today.plusDays(1);
        assertEquals(money("44"),charges(s,c).get(1).fee());
        assertFalse(needUtilities(s,find(s,"07")));
        assertTrue(charges(s,find(s,"07")).isEmpty());
    }
    @Test void periods(){
        State s=seed(); Contract c=importSample(s);
        assertEquals("3 кв. 2026",revenuePeriod(s,c));
        setRevenue(s,c,money("10"));
        assertFalse(needRevenue(s,c));
        s.today=LocalDate.of(2027,1,1);
        assertTrue(needRevenue(s,c));
        c.revenueMonths=1; assertEquals("2026-12",revenuePeriod(s,c));
        c.revenueMonths=12; assertEquals("2026",revenuePeriod(s,c));
    }
}
