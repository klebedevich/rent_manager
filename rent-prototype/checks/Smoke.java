import ru.team3.rent.Domain;
import java.time.LocalDate;
import static ru.team3.rent.Domain.*;
public class Smoke {
    static int checks;
    static void check(boolean v,String text){if(!v)throw new AssertionError(text);checks++;System.out.println("PASS: "+text);}
    static void rejects(Runnable r,String text){try{r.run();throw new AssertionError(text);}catch(IllegalArgumentException ex){check(true,text);}}
    public static void main(String[] args){
        State s=seed();check(s.contracts.size()==2,"two preloaded examples");
        Contract c=importSample(s);check(s.contracts.size()==3,"sample imported");
        rejects(()->importSample(s),"duplicate rejected");check(!reminder(s,c),"no reminder before date fixed");
        schedule(s,c,LocalDate.of(2026,12,30));check(!reminder(s,c),"future reminder hidden");
        schedule(s,c,c.suggestedDate);check(reminder(s,c)&&days(s,c)==13,"reminder 13 days before due date");
        check(needRevenue(s,c)&&needRent(s,c)&&needUtilities(s,c),"stale fields requested");
        rejects(()->submit(s,c,new Inputs(null,PAID,PAID)),"missing revenue rejected");
        rejects(()->submit(s,c,new Inputs(money("-1"),PAID,PAID)),"negative revenue rejected");
        submit(s,c,new Inputs(money("3450000"),PAID,PAID));
        check(c.indexedRent.equals(money("162000")),"8 percent index");check(c.proposedRent.equals(money("170100")),"5 percent applied after index");
        check(!c.confirmed&&c.draft.contains("170100.00"),"draft awaits approval");
        check(c.baseRent.equals(money("150000")),"base rent unchanged");
        check(calculate(c.baseRent,c.indexPercent,c.revenuePercent,c.revenueThreshold,money("3000000")).newRent().equals(money("162000")),"equal threshold does not increase");
        check(calculate(c.baseRent,c.indexPercent,c.revenuePercent,c.revenueThreshold,money("3000000.01")).newRent().equals(money("170100")),"above threshold increases");
        adjust(s,c,money("169000"),"test correction");check(c.draft.contains("169000.00")&&!c.confirmed,"adjustment regenerates draft");
        submit(s,c,new Inputs(money("3450000"),PAID,PAID));saveDraft(s,c,c.draft+"\nTest",false);check(!c.confirmed,"save does not confirm");
        saveDraft(s,c,c.draft,true);check(c.confirmed&&!reminder(s,c),"confirm closes reminder");rejects(()->saveDraft(s,c,c.draft,true),"repeat confirmation rejected");
        Contract b=find(s,"07");check(needUtilities(s,b)&&!reminder(s,b),"independent KU request");updatePayments(s,b,new Inputs(null,UNPAID,null));check(!needUtilities(s,b)&&UNPAID.equals(b.utilitiesStatus),"payment update without index");
        System.out.println("TOTAL: "+checks+" passed");
    }
}
