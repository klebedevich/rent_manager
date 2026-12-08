package ru.team3.rent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Бизнес-логика не зависит от Spring и внешних сервисов. */
public final class Domain {
    private Domain() {}
    public static final int NOTICE_DAYS = 14;
    public static final LocalDate DEMO_START = LocalDate.of(2026, 12, 2);
    public static final String PAID = "PAID", UNPAID = "UNPAID";
    public static final String SAMPLE_TEXT = """
        Договор аренды №12-АР/2025 от 15.12.2025.
        Арендатор: ООО «Ромашка». Объект: помещение 120 м².
        П. 4.1. Фиксированная арендная плата — 150 000 руб. в месяц.
        П. 4.2. Ежегодная индексация на 8%, ближайшая дата — 15.12.2026.
        П. 4.3. При квартальной выручке свыше 3 000 000 руб. индексированная ставка повышается на 5%.
        П. 5.1. За просрочку оплаты КУ предусмотрена пеня 0,1% в день.
        Демонстрационный документ. Не является реальным договором.
        """;

    public static class State {
        public LocalDate today = DEMO_START;
        public List<Contract> contracts = new ArrayList<>();
        public List<Event> events = new ArrayList<>();
    }
    public static class Contract {
        public String id, number, tenant, property, employee, source, terms, penalty;
        public LocalDate signed, suggestedDate, reviewDate, rentDue, revenueDate, utilitiesDate, rentDate, approvedOn;
        public BigDecimal baseRent, indexPercent, revenuePercent, revenueThreshold, revenue, accrued;
        public String utilitiesStatus, rentStatus;
        public BigDecimal oldRent, indexedRent, algorithmRent, proposedRent;
        public String draft, correction;
        public boolean confirmed;
    }
    public record Event(LocalDate date, String contract, String actor, String action) {}
    public record Inputs(BigDecimal revenue, String utilitiesStatus, String rentStatus) {}
    public record Calculation(BigDecimal oldRent, BigDecimal indexedRent, BigDecimal newRent) {}

    public static BigDecimal money(String n) { return new BigDecimal(n).setScale(2, RoundingMode.HALF_UP); }
    public static BigDecimal rounded(BigDecimal n) { return n.setScale(2, RoundingMode.HALF_UP); }
    public static State seed() {
        State s = new State();
        Contract b = sample("07", "07-АР/2024", "ИП Орлов (образец)", "Офис 75 м²", "Сотрудник Б", "95000", "6", "0", "3000000", LocalDate.of(2024,11,23), LocalDate.of(2027,11,23));
        b.reviewDate = b.suggestedDate; b.rentDue = DEMO_START.minusDays(9); b.rentStatus = UNPAID; b.rentDate = DEMO_START; b.source = "Готовый образец";
        Contract c = sample("03", "03-АР/2024", "ООО «Гелиос»", "Склад 90 м²", "Сотрудник А", "120000", "5", "0", "3000000", LocalDate.of(2024,3,10), LocalDate.of(2027,3,10));
        c.reviewDate = c.suggestedDate; c.rentDue = DEMO_START.minusDays(2); c.rentStatus = PAID; c.rentDate = DEMO_START; c.utilitiesStatus = PAID; c.utilitiesDate = DEMO_START; c.source = "Готовый образец";
        s.contracts.add(b); s.contracts.add(c);
        return s;
    }
    private static Contract sample(String id, String number, String tenant, String property, String employee, String base, String index, String extra, String threshold, LocalDate signed, LocalDate date) {
        Contract c = new Contract(); c.id=id; c.number=number; c.tenant=tenant; c.property=property; c.employee=employee;
        c.baseRent=money(base); c.accrued=c.baseRent; c.indexPercent=money(index); c.revenuePercent=money(extra); c.revenueThreshold=money(threshold);
        c.signed=signed; c.suggestedDate=date; c.penalty="Пеня 0,1% в день (условие образца; не рассчитывается)";
        c.terms="П. 4.2 — ежегодная индексация; п. 4.3 — повышение от выручки (если предусмотрено); п. 5.1 — санкции за КУ.";
        return c;
    }
    public static Contract importSample(State s) {
        require(s.contracts.stream().noneMatch(c -> c.id.equals("12")), "Этот образец уже загружен.");
        Contract c=sample("12","12-АР/2025","ООО «Ромашка»","Помещение 120 м²","Сотрудник А","150000","8","5","3000000",LocalDate.of(2025,12,15),LocalDate.of(2026,12,15));
        c.source="contract-12.pdf"; c.terms=SAMPLE_TEXT; c.revenue=money("3450000"); c.revenueDate=LocalDate.of(2026,9,1);
        c.rentDue=LocalDate.of(2026,12,5); c.rentStatus=PAID; c.rentDate=LocalDate.of(2026,11,1);
        c.utilitiesStatus=PAID; c.utilitiesDate=LocalDate.of(2026,11,1);
        s.contracts.add(0,c); event(s,c,"Загружен образец; OCR и извлечение условий — заглушки"); return c;
    }
    public static Contract find(State s,String id) { return s.contracts.stream().filter(c->c.id.equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Договор не найден.")); }
    public static void schedule(State s, Contract c, LocalDate date) {
        require(!c.confirmed,"Цикл уже подтверждён."); require(date!=null && date.isAfter(c.signed),"Дата пересчёта должна быть позже даты договора.");
        c.reviewDate=date; clearDraft(c); event(s,c,"Зафиксирована дата пересчёта: "+date);
    }
    public static boolean reminder(State s,Contract c) { return !c.confirmed && c.reviewDate!=null && !s.today.isBefore(c.reviewDate.minusDays(NOTICE_DAYS)); }
    public static boolean stale(LocalDate last,LocalDate today,int days) { return last==null || last.plusDays(days).isBefore(today); }
    public static boolean needRevenue(State s,Contract c) { return c.revenuePercent.signum()>0 && (c.revenue==null || stale(c.revenueDate,s.today,90)); }
    public static boolean needUtilities(State s,Contract c) { return c.utilitiesStatus==null || stale(c.utilitiesDate,s.today,30); }
    public static boolean needRent(State s,Contract c) { return c.rentStatus==null || stale(c.rentDate,s.today,30); }
    public static void updatePayments(State s, Contract c, Inputs in) {
        require(in!=null && (in.utilitiesStatus()!=null || in.rentStatus()!=null),"Нет статусов для обновления.");
        if(in.utilitiesStatus()!=null) validStatus(in.utilitiesStatus());
        if(in.rentStatus()!=null) validStatus(in.rentStatus());
        if(in.utilitiesStatus()!=null){c.utilitiesStatus=in.utilitiesStatus();c.utilitiesDate=s.today;}
        if(in.rentStatus()!=null){c.rentStatus=in.rentStatus();c.rentDate=s.today;}
        event(s,c,"Обновлены статусы оплаты КУ / аренды");
    }
    public static void submit(State s,Contract c,Inputs in) {
        require(reminder(s,c),"Сначала зафиксируйте дату и дождитесь окна напоминания (14 дней). Цикл не должен быть подтверждён.");
        require(in!=null,"Введите данные.");
        if (needRevenue(s,c)) require(in.revenue()!=null,"Укажите актуальную выручку.");
        if (needUtilities(s,c)) require(in.utilitiesStatus()!=null,"Укажите статус КУ.");
        if (needRent(s,c)) require(in.rentStatus()!=null,"Укажите статус аренды.");
        if (in.revenue()!=null) validMoney(in.revenue());
        if (in.utilitiesStatus()!=null) validStatus(in.utilitiesStatus());
        if (in.rentStatus()!=null) validStatus(in.rentStatus());
        if (in.revenue()!=null) { c.revenue=rounded(in.revenue()); c.revenueDate=s.today; }
        if (in.utilitiesStatus()!=null) { c.utilitiesStatus=in.utilitiesStatus(); c.utilitiesDate=s.today; }
        if (in.rentStatus()!=null) { c.rentStatus=in.rentStatus(); c.rentDate=s.today; }
        Calculation calc=calculate(c.baseRent,c.indexPercent,c.revenuePercent,c.revenueThreshold,c.revenue);
        c.oldRent=calc.oldRent(); c.indexedRent=calc.indexedRent(); c.algorithmRent=calc.newRent(); c.proposedRent=c.algorithmRent; c.correction=null; c.draft=letter(c); c.confirmed=false;
        event(s,c,"Данные проверены; рассчитана новая ставка, создан черновик письма");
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
        c.proposedRent=rounded(amount); c.correction=reason.strip(); c.draft=letter(c); event(s,c,"Сотрудник скорректировал ставку: "+c.correction);
    }
    public static void saveDraft(State s,Contract c,String draft,boolean confirm) {
        pending(c); require(draft!=null&&!draft.isBlank()&&draft.length()<=5000,"Письмо должно содержать от 1 до 5000 символов.");
        if(confirm) require(!needRevenue(s,c)&&!needUtilities(s,c)&&!needRent(s,c),"Данные устарели. Вернитесь к запросу данных.");
        c.draft=draft.strip();
        if(confirm){c.confirmed=true; c.approvedOn=s.today; event(s,c,"Расчёт и письмо подтверждены; отправки не было");}
        else event(s,c,"Черновик письма сохранён");
    }
    public static void pending(Contract c) { require(c.draft!=null && !c.confirmed,"Нет черновика, ожидающего подтверждения."); }
    public static void clearDraft(Contract c) {c.oldRent=null;c.indexedRent=null;c.algorithmRent=null;c.proposedRent=null;c.draft=null;c.correction=null;}
    public static void event(State s,Contract c,String action){s.events.add(new Event(s.today,c.number,c.employee,action));}
    public static long days(State s,Contract c){return c.reviewDate==null?0:ChronoUnit.DAYS.between(s.today,c.reviewDate);}
    public static void validMoney(BigDecimal n){require(n!=null && n.signum()>=0 && n.compareTo(new BigDecimal("1000000000000"))<=0 && n.scale()<=2,"Введите неотрицательную сумму до 1 трлн, максимум 2 знака после запятой.");}
    public static void validStatus(String status){require(PAID.equals(status)||UNPAID.equals(status),"Некорректный статус оплаты.");}
    public static void require(boolean condition,String message){if(!condition)throw new IllegalArgumentException(message);}
}
