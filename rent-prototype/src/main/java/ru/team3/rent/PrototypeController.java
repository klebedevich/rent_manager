package ru.team3.rent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import static ru.team3.rent.Domain.*;

/** Локальный REST API. Один демонстрационный сеанс, без авторизации. */
@RestController
@RequestMapping("/api")
public class PrototypeController {
    private final ObjectMapper mapper;
    private final Path file;
    private State state;
    public PrototypeController(ObjectMapper mapper,@Value("${prototype.data-file}") String path) throws IOException {
        this.mapper=mapper; this.file=Path.of(path).toAbsolutePath();
        this.state=Files.exists(file)?loadState():seed();
        if(!Files.exists(file)) persist(state);
    }
    private State loadState() throws IOException {
        JsonNode saved = mapper.readTree(file.toFile());
        State loaded = mapper.readerFor(State.class)
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(saved);
        for (int i = 0; i < loaded.contracts.size(); i++) {
            JsonNode previous = saved.path("contracts").get(i);
            Contract contract = loaded.contracts.get(i);
            if(!previous.has("area")){
                String[] parts=contract.property.split(" ");
                if(parts.length>=3 && parts[1].matches("[0-9]+")){
                    contract.property=parts[0]; contract.area=money(parts[1]);
                }
                if("12".equals(contract.id) && contract.paymentsByMonth.containsKey("2026-12")){
                    Payments old=contract.paymentsByMonth.get("2026-12");
                    contract.paymentsByMonth.put("2026-12",new Payments(
                        old.rent()!=null && LocalDate.of(2026,11,1).equals(old.rent().updatedOn())?null:old.rent(),
                        old.utilities()!=null && LocalDate.of(2026,11,1).equals(old.utilities().updatedOn())?null:old.utilities()));
                }
            }
            if (!previous.has("paymentsByMonth")) {
                migratePayments(contract, previous, loaded.today);
            }
            if (previous.path("confirmed").asBoolean()) {
                completeReview(contract, mapper.treeToValue(previous.get("approvedOn"), LocalDate.class));
            }
        }
        return loaded;
    }
    private void migratePayments(Contract contract, JsonNode previous, LocalDate today) throws IOException {
        contract.previousUtilitiesStatus = previous.path("utilitiesStatus").asText(null);
        contract.previousUtilitiesDate = mapper.treeToValue(previous.get("utilitiesDate"), LocalDate.class);
        if (!previous.hasNonNull("accrued")) return;

        BigDecimal accrued = mapper.treeToValue(previous.get("accrued"), BigDecimal.class);
        String status = previous.path("rentStatus").asText("");
        BigDecimal paid = switch (status) {
            case PAID -> accrued;
            case UNPAID -> money("0");
            default -> null;
        };
        LocalDate updatedOn = mapper.treeToValue(previous.get("rentDate"), LocalDate.class);
        LocalDate recordedOn = updatedOn == null ? today : updatedOn;
        contract.paymentsByMonth.put(YearMonth.from(recordedOn).toString(),
                new Payments(new Payment(accrued, paid, updatedOn), null));
    }
    private void persist(State s) throws IOException {
        Files.createDirectories(file.getParent()); Path tmp=Files.createTempFile(file.getParent(),"state-",".tmp");
        try { mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(),s); try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);} }
        finally {Files.deleteIfExists(tmp);}
    }
    // Копия перед изменением: при ошибке валидации/записи состояние не меняется.
    private void tick(){
        if(state.live) state.today=LocalDate.now(java.time.ZoneId.of("Europe/Moscow"));
        for(Contract c:state.contracts){
            String key=revenuePeriod(state,c);
            if(c.reports.containsKey(key) && !key.equals(c.reportPeriod)){
                c.revenue=c.reports.get(key); c.reportPeriod=key;
                clearDraft(c);
            }
        }
    }
    private State copy(){tick();return mapper.convertValue(state,State.class);}
    private Map<String,Object> commit(State next) throws IOException {persist(next);state=next;return view();}
    private Map<String,Object> view(){tick();
        List<Map<String,Object>> list=new ArrayList<>();
        for(Contract c:state.contracts){
            Map<String,Object> row=new LinkedHashMap<>(); row.put("contract",c); row.put("reminder",reminder(state,c)); row.put("days",days(state,c));
            row.put("needRevenue",needRevenue(state,c));row.put("needUtilities",needUtilities(state,c));row.put("needRent",needRent(state,c));
            row.put("rentPayment", paymentSummary(currentRentPayment(state,c)));
            row.put("utilitiesPayment", paymentSummary(currentUtilitiesPayment(state,c)));
            row.put("charges",charges(state,c)); row.put("revenuePeriod",revenuePeriod(state,c));
            row.put("rentOverdue", rentOverdue(state,c));
            row.put("reviewOverdue", c.reviewDate != null && state.today.isAfter(c.reviewDate));
            row.put("effectiveRent", effectiveRent(state, c));
            row.put("latestReview", latestReview(c));
            list.add(row);
        }
        return Map.of("today",state.today,"contracts",list,"noticeDays",NOTICE_DAYS,
                "live",state.live,"paymentPeriod",paymentPeriod(state));
    }
    @GetMapping("/state") public synchronized Map<String,Object> get(){return view();}
    @PostMapping("/upload") public synchronized Map<String,Object> upload(@RequestParam("file") MultipartFile uploaded) throws IOException {
        require(!uploaded.isEmpty(),"Выберите файл образца.");
        byte[] example; try(var in=new ClassPathResource("static/contract-12.pdf").getInputStream()){example=in.readAllBytes();}
        require(Arrays.equals(example,uploaded.getBytes()),"OCR — заглушка: загрузите именно демонстрационный contract-12.pdf, скачанный здесь.");
        State next=copy();importSample(next);return commit(next);
    }
    public record DateRequest(LocalDate date){}
    @PostMapping("/contracts/{id}/schedule") public synchronized Map<String,Object> scheduleDate(@PathVariable String id,@RequestBody DateRequest r) throws IOException {State next=copy();schedule(next,find(next,id),r.date());return commit(next);}
    public record Edit(BigDecimal baseRent, BigDecimal indexPercent, BigDecimal revenuePercent, BigDecimal revenueThreshold,
        String number,String tenant,String property,BigDecimal area,LocalDate signed,LocalDate reviewDate,
        Integer indexMonths,Integer revenueMonths,BigDecimal penaltyRate,Integer dueDay) {}
    private static String clean(String value){
        require(value!=null && !value.isBlank() && value.length()<=200,"Заполните реквизиты договора.");
        return value.strip();
    }
    private static int interval(Integer n){
        require(n!=null && List.of(1,3,12).contains(n),"Укажите месяц, квартал или год.");
        return n;
    }
    @PostMapping("/contracts/{id}/terms")
    public synchronized Map<String,Object> terms(@PathVariable String id, @RequestBody Edit e) throws IOException {
        State next=copy();
        Contract c=find(next,id);
        if(e.number()!=null){
            c.number=clean(e.number()); c.tenant=clean(e.tenant()); c.property=clean(e.property());
            require(next.contracts.stream().noneMatch(x->x!=c && x.number.equalsIgnoreCase(c.number)),"Номер уже используется.");
            validMoney(e.area()); require(e.area().signum()>0,"Укажите площадь."); c.area=e.area();
            require(e.signed()!=null,"Введите дату договора."); c.signed=e.signed();
            schedule(next,c,e.reviewDate());
            if(latestReview(c)==null) c.suggestedDate=c.reviewDate;
            c.indexMonths=interval(e.indexMonths()); c.revenueMonths=interval(e.revenueMonths());
            validMoney(e.penaltyRate()); c.penaltyRate=e.penaltyRate();
            if(hasKU(c)){
                require(e.dueDay()!=null && e.dueDay()>=1 && e.dueDay()<=31,"Срок оплаты от 1 до 31.");
                c.dueDay=e.dueDay();
            }
        }
        updateTerms(next,c,new Terms(e.baseRent(),e.indexPercent(),e.revenuePercent(),e.revenueThreshold()));
        if(c.draft!=null){
            if(needRevenue(next,c)||needRent(next,c)||needUtilities(next,c)) clearDraft(c);
            else calculateDraft(c);
        }
        return commit(next);
    }
    @PostMapping("/contracts/{id}/revenue")
    public synchronized Map<String,Object> revenue(@PathVariable String id,@RequestBody Inputs r) throws IOException {
        State next=copy(); setRevenue(next,find(next,id),r.revenue()); return commit(next);
    }
    @PostMapping("/contracts/{id}/calculate") public synchronized Map<String,Object> calculateRent(@PathVariable String id,@RequestBody Inputs r) throws IOException {State next=copy();submit(next,find(next,id),r);return commit(next);}
    @PostMapping("/contracts/{id}/arrears")
    public synchronized Map<String,Object> arrears(@PathVariable String id,@RequestBody Inputs r) throws IOException {
        State next=copy(); Contract c=find(next,id);
        require(r.period()!=null && r.period().compareTo(paymentPeriod(next))<0 && hasKU(c),"Проверьте период.");
        Payments saved=c.paymentsByMonth.get(r.period());
        require(saved!=null && saved.utilities()!=null,"Счёт не найден.");
        Payment old=saved.utilities();
        validMoney(r.utilitiesPaid());
        require(r.utilitiesPaid().compareTo(old.paid())>=0 && r.utilitiesPaid().compareTo(old.accrued())<=0,"Проверьте сумму оплаты.");
        var history=c.utilityHistory.computeIfAbsent(r.period(),k->new ArrayList<>());
        if(history.isEmpty()) history.add(old);
        require(!old.updatedOn().isAfter(next.today),"Проверьте дату оплаты.");
        Payment updated=new Payment(old.accrued(),rounded(r.utilitiesPaid()),next.today);
        history.add(updated);
        c.paymentsByMonth.put(r.period(),new Payments(saved.rent(),updated));
        return commit(next);
    }
    @PostMapping("/contracts/{id}/payments") public synchronized Map<String,Object> payments(@PathVariable String id,@RequestBody Inputs r) throws IOException {State next=copy();updatePayments(next,find(next,id),r);return commit(next);}
    public record Adjustment(BigDecimal amount,String reason){}
    @PostMapping("/contracts/{id}/adjust") public synchronized Map<String,Object> adjustRent(@PathVariable String id,@RequestBody Adjustment r) throws IOException {State next=copy();adjust(next,find(next,id),r.amount(),r.reason());return commit(next);}
    public record DraftRequest(String draft, LocalDate reviewDate){}
    @PostMapping("/contracts/{id}/draft")
    public synchronized Map<String,Object> draft(@PathVariable String id, @RequestBody DraftRequest request) throws IOException {
        return saveLetter(id, request, false);
    }
    @PostMapping("/contracts/{id}/confirm")
    public synchronized Map<String,Object> confirm(@PathVariable String id, @RequestBody DraftRequest request) throws IOException {
        return saveLetter(id, request, true);
    }
    private Map<String,Object> saveLetter(String id, DraftRequest request, boolean confirm) throws IOException {
        State next = copy();
        Contract contract = find(next, id);
        require(request.reviewDate() == null || request.reviewDate().equals(contract.reviewDate),
                "Дата пересчёта изменилась. Обновите страницу.");
        saveDraft(next, contract, request.draft(), confirm);
        return commit(next);
    }
    @PostMapping("/clock") public synchronized Map<String,Object> clock(@RequestBody DateRequest r) throws IOException {State next=copy();require(r.date()!=null && r.date().getYear()>=1900 && r.date().getYear()<9999,"Проверьте дату.");next.live=false;next.today=r.date();return commit(next);}
    @PostMapping("/today") public synchronized Map<String,Object> today() throws IOException {
        State next=copy(); next.live=true; next.today=LocalDate.now(java.time.ZoneId.of("Europe/Moscow"));return commit(next);
    }
    @PostMapping("/reset") public synchronized Map<String,Object> reset() throws IOException {return commit(seed());}
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Map<String,String>> bad(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("message",e.getMessage()));}
    @ExceptionHandler(IOException.class) public ResponseEntity<Map<String,String>> io(IOException e){return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("message","Не удалось прочитать или сохранить локальные данные. Проверьте права на папку проекта."));}
}
