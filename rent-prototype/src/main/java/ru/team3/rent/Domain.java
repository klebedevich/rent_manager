package ru.team3.rent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Бизнес-логика не зависит от Spring и внешних сервисов. */
public final class Domain {
    private Domain() {}
    public static final int NOTICE_DAYS = 14;
    public static final LocalDate DEMO_START = LocalDate.of(2026, 12, 9);
    public static final String PAID = "PAID", UNPAID = "UNPAID", PARTIAL = "PARTIAL";
    private static final BigDecimal ZERO = money("0");
    public static final String SAMPLE_TEXT = """
        Договор аренды №12-АР/2025 от 15.12.2025.
        Арендатор: ООО «Ромашка». Объект: помещение 120 м².
        П. 4.1. Фиксированная арендная плата — 150 000 руб. в месяц.
        П. 4.2. Ежегодная индексация на 8%, ближайшая дата — 15.12.2026.
        П. 4.3. При квартальной выручке свыше 3 000 000 руб. индексированная ставка повышается на 5%.
        П. 5.1. Оплата коммунальных услуг производится ежемесячно не позднее 5-го числа текущего месяца. За каждый день просрочки начисляется пеня в размере 0,1% от суммы задолженности.
        Демонстрационный документ. Не является реальным договором.
        """;

    public static class State {
        public boolean live;
        public LocalDate today = DEMO_START;
        public List<Contract> contracts = new ArrayList<>();
    }
    public static class Contract {
        public String id, number, tenant, property, employee, source, terms, penalty;
        public LocalDate signed, suggestedDate, reviewDate, rentDue, revenueDate;
        public BigDecimal baseRent, indexPercent, revenuePercent, revenueThreshold, revenue;
        public String previousUtilitiesStatus, reportPeriod;
        public int indexMonths=12, revenueMonths=3, dueDay=5;
        public BigDecimal area, penaltyRate=money("0.1");
        public Map<String,BigDecimal> reports=new LinkedHashMap<>();
        public Map<String,List<Payment>> utilityHistory=new LinkedHashMap<>();
        public LocalDate previousUtilitiesDate;
        public Map<String, Payments> paymentsByMonth = new LinkedHashMap<>();
        public BigDecimal oldRent, indexedRent, algorithmRent, proposedRent;
        public String draft, correction;
        public List<CompletedReview> completedReviews = new ArrayList<>();
    }
    public record Inputs(BigDecimal revenue, BigDecimal rentPaid, BigDecimal utilitiesAccrued,
                         BigDecimal utilitiesPaid, String period, BigDecimal expectedRentAccrued) {}
    public record Payment(BigDecimal accrued, BigDecimal paid, LocalDate updatedOn) {}
    public record Payments(Payment rent, Payment utilities) {}
    public record PaymentSummary(BigDecimal accrued, BigDecimal paid, BigDecimal balance,
                                 String status, LocalDate updatedOn) {}
    public record Calculation(BigDecimal oldRent, BigDecimal indexedRent, BigDecimal newRent) {}
    public record Terms(BigDecimal baseRent, BigDecimal indexPercent, BigDecimal revenuePercent,
                        BigDecimal revenueThreshold) {}
    public record CompletedReview(LocalDate reviewDate, LocalDate approvedOn, Terms terms, BigDecimal revenue,
                                  BigDecimal indexedRent, BigDecimal algorithmRent, BigDecimal rate,
                                  String draft, String correction) {}

    public static BigDecimal money(String n) { return new BigDecimal(n).setScale(2, RoundingMode.HALF_UP); }
    public static BigDecimal rounded(BigDecimal n) { return n.setScale(2, RoundingMode.HALF_UP); }
    public static State seed() {
        State s = new State();
        Contract b = sample("07", "07-АР/2024", "ИП Орлов (образец)", "Офис 75 м²", "Сотрудник Б", "95000", "6", "0", "3000000", LocalDate.of(2024,11,23), LocalDate.of(2027,11,23));
        b.penaltyRate=ZERO; b.terms="Офис 75 м². Ежегодная индексация 6%."; b.reviewDate = b.suggestedDate; b.rentDue = DEMO_START.minusDays(6); b.source = "Готовый образец";
        b.paymentsByMonth.put(paymentPeriod(s), new Payments(new Payment(b.baseRent, ZERO, DEMO_START), null));
        Contract c = sample("03", "03-АР/2024", "ООО «Гелиос»", "Склад 90 м²", "Сотрудник А", "120000", "5", "0", "3000000", LocalDate.of(2024,3,10), LocalDate.of(2027,3,10));
        c.reviewDate = c.suggestedDate; c.rentDue = DEMO_START.minusDays(2); c.source = "Готовый образец";
        c.paymentsByMonth.put(paymentPeriod(s), new Payments(
                new Payment(c.baseRent, c.baseRent, DEMO_START), new Payment(money("6000"), money("6000"), DEMO_START)));
        s.contracts.add(b); s.contracts.add(c);
        String[] tenants={"ООО «Маяк»","ИП Белова","ООО «Север»","ООО «Контур»","ИП Соколов","ООО «Линия»","ООО «Вектор»","ИП Громова"};
        String[] objects={"Магазин","Студия","Склад","Офис","Кафе","Салон","Павильон","Мастерская"};
        int[] days={-3,0,5,11,24,56,83,120};
        for(int i=0;i<tenants.length;i++){
            String id=String.valueOf(20+i);
            LocalDate date=DEMO_START.plusDays(days[i]);
            Contract d=sample(id,id+"-АР/"+date.minusYears(1).getYear(),tenants[i],objects[i]+" "+(40+i*15)+" м²",
                i%2==0?"Сотрудник А":"Сотрудник Б",String.valueOf(48000+17000*i),
                String.valueOf(4+i%5),i==2?"5":"0","3000000",date.minusYears(1),date);
            d.source="Готовый образец"; d.rentDue=DEMO_START.withDayOfMonth(5);
            if(i!=4)d.reviewDate=date;
            if(i%2==0)d.penaltyRate=ZERO;
            d.terms=d.tenant+". "+d.property+" "+d.area.intValue()+" м². Ставка "+d.baseRent+" ₽/мес. Индексация "+d.indexPercent+"% ежегодно."
                +(hasKU(d)?" Оплата КУ до 5-го числа, пеня 0,1% в день.":"")
                +(i==2?" Повышение на 5% при квартальной выручке свыше 3 000 000 ₽.":"");
            d.paymentsByMonth.put(paymentPeriod(s),new Payments(i==5?null:new Payment(d.baseRent,d.baseRent,s.today),
                hasKU(d)?new Payment(money("8000"),money(i==5?"3000":"8000"),s.today):null));
            if(i==1)calculateDraft(d);
            s.contracts.add(d);
        }
        return s;
    }
    private static Contract sample(String id, String number, String tenant, String property, String employee, String base, String index, String extra, String threshold, LocalDate signed, LocalDate date) {
        Contract c = new Contract(); c.id=id; c.number=number; c.tenant=tenant; c.property=property.split(" ")[0]; c.area=money(property.split(" ")[1]); c.employee=employee;
        c.baseRent=money(base); c.indexPercent=money(index); c.revenuePercent=money(extra); c.revenueThreshold=money(threshold);
        c.signed=signed; c.suggestedDate=date; c.penalty=null;
        c.terms="П. 4.2 — ежегодная индексация; п. 4.3 — повышение от выручки (если предусмотрено); п. 5.1 — санкции за КУ.";
        return c;
    }
    public static Contract importSample(State s) {
        require(s.contracts.stream().noneMatch(c -> c.id.equals("12")), "Этот образец уже загружен.");
        Contract c=sample("12","12-АР/2025","ООО «Ромашка»","Помещение 120 м²","Сотрудник А","150000","8","5","3000000",LocalDate.of(2025,12,15),LocalDate.of(2026,12,15));
        c.source="contract-12.pdf"; c.terms=SAMPLE_TEXT; c.revenue=money("3450000"); c.revenueDate=LocalDate.of(2026,9,1);
        c.rentDue = LocalDate.of(2026,12,5);
        LocalDate oldUpdate = LocalDate.of(2026,11,1);
        c.paymentsByMonth.put(YearMonth.from(oldUpdate).toString(), new Payments(
                new Payment(c.baseRent, c.baseRent, oldUpdate), new Payment(money("10000"), money("10000"), oldUpdate)));
        s.contracts.add(0,c); return c;
    }
    public static Contract find(State s,String id) { return s.contracts.stream().filter(c->c.id.equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Договор не найден.")); }
    public static void schedule(State s, Contract c, LocalDate date) {
        require(date != null && date.isAfter(c.signed), "Дата пересчёта должна быть позже даты договора.");
        CompletedReview previous = latestReview(c);
        require(previous == null || date.isAfter(previous.reviewDate()),
                "Дата следующего пересчёта должна быть позже завершённого.");
        if (!date.equals(c.reviewDate)) {
            c.reviewDate = date;
            clearDraft(c);
        }
    }
    public static boolean reminder(State s,Contract c) { return c.reviewDate!=null && !s.today.isBefore(c.reviewDate.minusDays(NOTICE_DAYS)); }
    public static boolean stale(LocalDate last,LocalDate today,int days) { return last==null || last.plusDays(days).isBefore(today); }
    public static String revenuePeriod(State s, Contract c) {
        int months = c.revenueMonths;
        YearMonth current = YearMonth.from(s.today);
        YearMonth start = current.minusMonths((current.getMonthValue()-1)%months + months);
        return months == 12 ? String.valueOf(start.getYear()) : months == 3
            ? ((start.getMonthValue()-1)/3+1)+" кв. "+start.getYear() : start.toString();
    }
    public static boolean needRevenue(State s, Contract c) {
        return c.revenuePercent.signum()>0 && (c.revenue==null || !revenuePeriod(s,c).equals(c.reportPeriod));
    }
    public static void setRevenue(State s, Contract c, BigDecimal value) {
        require(c.revenuePercent.signum()>0,"Выручка не предусмотрена.");
        validMoney(value);
        c.revenue=rounded(value); c.revenueDate=s.today; c.reportPeriod=revenuePeriod(s,c);
        c.reports.put(c.reportPeriod,c.revenue);
        if(c.draft!=null) calculateDraft(c);
    }
    public static boolean hasKU(Contract c) { return c.penaltyRate!=null && c.penaltyRate.signum()>0; }
    public record Charge(String period, LocalDate due, long days, BigDecimal balance, BigDecimal fee, BigDecimal total) {}
    public static List<Charge> charges(State s, Contract c) {
        List<Charge> result=new ArrayList<>();
        if(!hasKU(c)) return result;
        for(var entry:c.paymentsByMonth.entrySet()){
            String key=entry.getKey();
            if(key.compareTo(paymentPeriod(s))>0) continue;
            Payment p=entry.getValue().utilities();
            if(p==null || p.paid()==null) continue;
            YearMonth month=YearMonth.parse(key);
            LocalDate due=month.atDay(Math.min(c.dueDay,month.lengthOfMonth()));
            LocalDate cursor=due;
            BigDecimal sum=ZERO, balance=p.accrued().subtract(p.paid());
            // Первая запись задаёт исходный остаток. Изменения действуют со следующего дня.
            var history=c.utilityHistory.getOrDefault(key,List.of(p));
            balance=history.get(0).accrued().subtract(history.get(0).paid());
            for(Payment event:history){
                if(event.updatedOn().isAfter(s.today)) break;
                if(event.updatedOn().isAfter(cursor)){
                    sum=sum.add(balance.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(cursor,event.updatedOn()))));
                    cursor=event.updatedOn();
                }
                balance=event.accrued().subtract(event.paid());
            }
            if(s.today.isAfter(cursor)) sum=sum.add(balance.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(cursor,s.today))));
            BigDecimal fee=rounded(sum.multiply(c.penaltyRate).movePointLeft(2));
            result.add(new Charge(key,due,Math.max(0,ChronoUnit.DAYS.between(due,s.today)),balance,fee,balance.add(fee)));
        }
        return result;
    }
    public static String paymentPeriod(State s) {
        return YearMonth.from(s.today).toString();
    }
    private static Payments currentPayments(State s, Contract c) {
        return c.paymentsByMonth.getOrDefault(paymentPeriod(s), new Payments(null, null));
    }
    public static Payment currentRentPayment(State s, Contract c) {
        Payment saved = currentPayments(s,c).rent();
        return saved == null ? new Payment(effectiveRent(s,c), null, null) : saved;
    }
    public static Payment currentUtilitiesPayment(State s, Contract c) {
        return hasKU(c)?currentPayments(s,c).utilities():null;
    }
    public static PaymentSummary paymentSummary(Payment payment) {
        if (payment == null) return null;
        BigDecimal balance = payment.paid() == null ? null : payment.accrued().subtract(payment.paid());
        String status = null;
        if (balance != null) {
            status = balance.signum() == 0 ? PAID : payment.paid().signum() == 0 ? UNPAID : PARTIAL;
        }
        return new PaymentSummary(payment.accrued(), payment.paid(), balance, status, payment.updatedOn());
    }
    public static boolean needUtilities(State s,Contract c) {
        Payment payment = currentUtilitiesPayment(s,c);
        return hasKU(c) && (payment == null || payment.paid() == null);
    }
    public static boolean needRent(State s,Contract c) {
        Payment payment = currentRentPayment(s,c);
        return payment.paid() == null;
    }
    public static boolean rentOverdue(State s, Contract c) {
        for (var entry : c.paymentsByMonth.entrySet()) {
            Payment rent = entry.getValue().rent();
            if (rent == null || rent.paid() == null || rent.paid().compareTo(rent.accrued()) >= 0) {
                continue;
            }
            YearMonth month = YearMonth.parse(entry.getKey());
            LocalDate due = month.equals(YearMonth.from(DEMO_START)) ? c.rentDue
                    : month.atDay(Math.min(c.rentDue.getDayOfMonth(), month.lengthOfMonth()));
            if (s.today.isAfter(due)) return true;
        }
        return false;
    }
    public static void updatePayments(State s, Contract c, Inputs in) {
        require(in != null && hasPayment(in), "Укажите суммы оплаты.");
        String period = paymentPeriod(s);
        require(in.period() == null || period.equals(in.period()),
                "Расчётный месяц изменился. Обновите страницу.");
        Payments current = currentPayments(s,c);
        Payment rent = current.rent();
        Payment utilities = current.utilities();
        if (in.rentPaid() != null) {
            BigDecimal accrued = currentRentPayment(s,c).accrued();
            require(in.expectedRentAccrued() == null || accrued.compareTo(in.expectedRentAccrued()) == 0,
                    "Сумма начисления аренды изменилась. Обновите страницу.");
            rent = recordPayment(accrued, in.rentPaid(), s.today);
        }
        if (in.utilitiesAccrued() != null || in.utilitiesPaid() != null) {
            require(in.utilitiesAccrued() != null && in.utilitiesPaid() != null,
                    "Укажите сумму по счёту КУ и фактическую оплату.");
            require(hasKU(c),"КУ не предусмотрены договором.");
            var history=c.utilityHistory.computeIfAbsent(period,k->new ArrayList<>());
            if(history.isEmpty() && utilities!=null && utilities.paid()!=null) history.add(utilities);
            require(history.isEmpty() || !history.get(history.size()-1).updatedOn().isAfter(s.today),"Вернитесь к дате последней оплаты или позже.");
            utilities = recordPayment(in.utilitiesAccrued(), in.utilitiesPaid(), s.today);
            history.add(utilities);
        }
        c.paymentsByMonth.put(period, new Payments(rent, utilities));
    }
    private static boolean hasPayment(Inputs in) {
        return in.rentPaid() != null || in.utilitiesAccrued() != null || in.utilitiesPaid() != null;
    }
    private static Payment recordPayment(BigDecimal accrued, BigDecimal paid, LocalDate date) {
        validMoney(accrued);
        validMoney(paid);
        require(paid.compareTo(accrued) <= 0, "Оплата не может превышать начисление.");
        return new Payment(rounded(accrued), rounded(paid), date);
    }
    public static void submit(State s,Contract c,Inputs in) {
        require(c.reviewDate != null, "Сначала зафиксируйте дату пересчёта.");
        require(in!=null,"Введите данные.");
        if (needRevenue(s,c)) require(in.revenue()!=null,"Укажите актуальную выручку.");
        if (needUtilities(s,c)) require(in.utilitiesAccrued()!=null && in.utilitiesPaid()!=null, "Укажите суммы оплаты КУ.");
        if (needRent(s,c)) require(in.rentPaid()!=null, "Укажите оплаченную сумму аренды.");
        if (in.revenue()!=null) validMoney(in.revenue());
        if (hasPayment(in)) updatePayments(s,c,in);
        if (in.revenue()!=null) { setRevenue(s,c,in.revenue()); }
        calculateDraft(c);
    }
    public static void updateTerms(State s, Contract c, Terms terms) {
        require(terms != null, "Укажите условия договора.");
        validMoney(terms.baseRent());
        validMoney(terms.indexPercent());
        validMoney(terms.revenuePercent());
        validMoney(terms.revenueThreshold());
        require(terms.baseRent().signum() > 0, "Ставка должна быть положительной.");
        Terms updated = new Terms(rounded(terms.baseRent()), rounded(terms.indexPercent()),
                rounded(terms.revenuePercent()), rounded(terms.revenueThreshold()));
        if (updated.equals(termsOf(c))) {
            return;
        }
        c.baseRent = updated.baseRent();
        c.indexPercent = updated.indexPercent();
        c.revenuePercent = updated.revenuePercent();
        c.revenueThreshold = updated.revenueThreshold();
        if (c.draft != null) {
            if (needRevenue(s,c) || needUtilities(s,c) || needRent(s,c)) {
                clearDraft(c);
            } else {
                calculateDraft(c);
            }
        }
    }
    private static Terms termsOf(Contract c) {
        return new Terms(c.baseRent, c.indexPercent, c.revenuePercent, c.revenueThreshold);
    }
    public static void calculateDraft(Contract c) {
        Calculation result = calculate(c.baseRent, c.indexPercent, c.revenuePercent, c.revenueThreshold, c.revenue);
        c.oldRent = result.oldRent();
        c.indexedRent = result.indexedRent();
        c.algorithmRent = result.newRent();
        c.proposedRent = result.newRent();
        c.correction = null;
        c.draft = letter(c);
    }
    public static Calculation calculate(BigDecimal base,BigDecimal index,BigDecimal extra,BigDecimal threshold,BigDecimal revenue) {
        BigDecimal indexed=rounded(base.multiply(BigDecimal.ONE.add(index.movePointLeft(2))));
        boolean increase=extra.signum()>0 && revenue!=null && revenue.compareTo(threshold)>0;
        BigDecimal total=increase ? rounded(indexed.multiply(BigDecimal.ONE.add(extra.movePointLeft(2)))) : indexed;
        return new Calculation(rounded(base),indexed,total);
    }
    public static String letter(Contract c) {
        return "Уважаемый арендатор "+c.tenant+"!\n\nСообщаем, что с "+c.reviewDate+" арендная плата по договору №"+c.number+" составит "+c.proposedRent.toPlainString()+" руб. в месяц.\nОснование: п. 4.2 и, если применимо, п. 4.3 договора. Прежняя ставка: "+c.oldRent.toPlainString()+" руб.\n"+(c.correction==null?"":"Уточнение сотрудника: "+c.correction+"\n")+"\nС уважением, управляющая компания.";
    }
    public static void adjust(State s,Contract c,BigDecimal amount,String reason) {
        pending(c); require(!needRevenue(s,c)&&!needUtilities(s,c)&&!needRent(s,c),"Исходные данные устарели. Пересчитайте ставку."); validMoney(amount); require(amount.signum()>0,"Ставка должна быть положительной."); require(reason!=null&&!reason.isBlank()&&reason.length()<=300,"Укажите причину (до 300 символов).");
        c.proposedRent=rounded(amount); c.correction=reason.strip(); c.draft=letter(c);
    }
    public static void saveDraft(State s,Contract c,String draft,boolean confirm) {
        pending(c); require(draft!=null&&!draft.isBlank()&&draft.length()<=5000,"Письмо должно содержать от 1 до 5000 символов.");
        if(confirm) require(!needRevenue(s,c)&&!needUtilities(s,c)&&!needRent(s,c),"Данные устарели. Вернитесь к запросу данных.");
        c.draft=draft.strip();
        if (confirm) {
            completeReview(c, s.today);
        }
    }
    static void completeReview(Contract c, LocalDate approvedOn) {
        CompletedReview completed = new CompletedReview(c.reviewDate, approvedOn, termsOf(c), c.revenue,
                c.indexedRent, c.algorithmRent, c.proposedRent, c.draft, c.correction);
        c.completedReviews.add(completed);
        c.baseRent = completed.rate();
        c.reviewDate = completed.reviewDate().plusMonths(c.indexMonths);
        clearDraft(c);
    }
    public static CompletedReview latestReview(Contract c) {
        return c.completedReviews.isEmpty() ? null : c.completedReviews.get(c.completedReviews.size() - 1);
    }
    public static BigDecimal effectiveRent(State s, Contract c) {
        List<CompletedReview> reviews = c.completedReviews;
        for (int i = reviews.size() - 1; i >= 0; i--) {
            CompletedReview review = reviews.get(i);
            if (!s.today.isBefore(review.reviewDate())) {
                return review.rate();
            }
        }
        return reviews.isEmpty() ? c.baseRent : reviews.get(0).terms().baseRent();
    }
    public static void pending(Contract c) { require(c.draft!=null,"Нет черновика, ожидающего подтверждения."); }
    public static void clearDraft(Contract c) {c.oldRent=null;c.indexedRent=null;c.algorithmRent=null;c.proposedRent=null;c.draft=null;c.correction=null;}
    public static long days(State s,Contract c){return c.reviewDate==null?0:ChronoUnit.DAYS.between(s.today,c.reviewDate);}
    public static void validMoney(BigDecimal n){require(n!=null && n.signum()>=0 && n.compareTo(new BigDecimal("1000000000000"))<=0 && n.scale()<=2,"Введите неотрицательную сумму до 1 трлн, максимум 2 знака после запятой.");}
    public static void require(boolean condition,String message){if(!condition)throw new IllegalArgumentException(message);}
}
