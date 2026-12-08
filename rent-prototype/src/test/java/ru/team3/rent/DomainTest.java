package ru.team3.rent;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static ru.team3.rent.Domain.*;

class DomainTest {
    @Test void mainScenario() {
        State s=seed(); Contract c=importSample(s);
        assertFalse(reminder(s,c)); assertNull(c.reviewDate);
        schedule(s,c,c.suggestedDate); assertTrue(reminder(s,c)); assertEquals(13,days(s,c));
        assertTrue(needRevenue(s,c)); assertTrue(needUtilities(s,c)); assertTrue(needRent(s,c));
        assertThrows(IllegalArgumentException.class,()->submit(s,c,new Inputs(null,PAID,PAID)));
        submit(s,c,new Inputs(money("3450000"),PAID,PAID));
        assertEquals(money("162000"),c.indexedRent); assertEquals(money("170100"),c.proposedRent);
        assertFalse(c.confirmed); assertTrue(c.draft.contains("170100.00"));
        assertEquals(money("150000"),c.baseRent);
        saveDraft(s,c,c.draft+"\nПроверено.",false); assertFalse(c.confirmed);
        saveDraft(s,c,c.draft,true); assertTrue(c.confirmed); assertFalse(reminder(s,c));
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
        Contract b=find(s,"07");assertTrue(needUtilities(s,b));assertFalse(reminder(s,b));
        updatePayments(s,b,new Inputs(null,UNPAID,null));assertFalse(needUtilities(s,b));
        assertEquals(UNPAID,b.utilitiesStatus);
    }
    @Test void adjustmentAndValidation() {
        State s=seed();Contract c=importSample(s);schedule(s,c,c.suggestedDate);
        assertThrows(IllegalArgumentException.class,()->importSample(s));
        assertThrows(IllegalArgumentException.class,()->submit(s,c,new Inputs(money("-1"),PAID,PAID)));
        submit(s,c,new Inputs(money("3450000"),PAID,PAID));
        adjust(s,c,money("169000"),"Согласованная ставка");assertTrue(c.draft.contains("169000.00"));assertFalse(c.confirmed);
        schedule(s,c,LocalDate.of(2026,12,20));assertNull(c.draft);
    }
}
