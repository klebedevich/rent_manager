package ru.team3.rent;

import com.fasterxml.jackson.databind.ObjectMapper;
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
        this.state=Files.exists(file)?mapper.readValue(file.toFile(),State.class):seed();
        if(!Files.exists(file)) persist(state);
    }
    private void persist(State s) throws IOException {
        Files.createDirectories(file.getParent()); Path tmp=Files.createTempFile(file.getParent(),"state-",".tmp");
        try { mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(),s); try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);} }
        finally {Files.deleteIfExists(tmp);}
    }
    // Копия перед изменением: при ошибке валидации/записи состояние не меняется.
    private State copy(){return mapper.convertValue(state,State.class);}
    private Map<String,Object> commit(State next) throws IOException {persist(next);state=next;return view();}
    private Map<String,Object> view(){
        List<Map<String,Object>> list=new ArrayList<>();
        for(Contract c:state.contracts){
            Map<String,Object> row=new LinkedHashMap<>(); row.put("contract",c); row.put("reminder",reminder(state,c)); row.put("days",days(state,c));
            row.put("needRevenue",needRevenue(state,c));row.put("needUtilities",needUtilities(state,c));row.put("needRent",needRent(state,c));
            row.put("rentOverdue",UNPAID.equals(c.rentStatus)&&state.today.isAfter(c.rentDue));
            row.put("reviewOverdue",!c.confirmed&&c.reviewDate!=null&&state.today.isAfter(c.reviewDate));
            row.put("effectiveRent",c.confirmed&&!state.today.isBefore(c.reviewDate)?c.proposedRent:c.baseRent);
            list.add(row);
        }
        return Map.of("today",state.today,"contracts",list,"events",state.events,"noticeDays",NOTICE_DAYS);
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
    @PostMapping("/contracts/{id}/calculate") public synchronized Map<String,Object> calculateRent(@PathVariable String id,@RequestBody Inputs r) throws IOException {State next=copy();submit(next,find(next,id),r);return commit(next);}
    @PostMapping("/contracts/{id}/payments") public synchronized Map<String,Object> payments(@PathVariable String id,@RequestBody Inputs r) throws IOException {State next=copy();updatePayments(next,find(next,id),r);return commit(next);}
    public record Adjustment(BigDecimal amount,String reason){}
    @PostMapping("/contracts/{id}/adjust") public synchronized Map<String,Object> adjustRent(@PathVariable String id,@RequestBody Adjustment r) throws IOException {State next=copy();adjust(next,find(next,id),r.amount(),r.reason());return commit(next);}
    public record DraftRequest(String draft){}
    @PostMapping("/contracts/{id}/draft") public synchronized Map<String,Object> draft(@PathVariable String id,@RequestBody DraftRequest r) throws IOException {State next=copy();saveDraft(next,find(next,id),r.draft(),false);return commit(next);}
    @PostMapping("/contracts/{id}/confirm") public synchronized Map<String,Object> confirm(@PathVariable String id,@RequestBody DraftRequest r) throws IOException {State next=copy();saveDraft(next,find(next,id),r.draft(),true);return commit(next);}
    @PostMapping("/clock") public synchronized Map<String,Object> clock(@RequestBody DateRequest r) throws IOException {State next=copy();require(r.date()!=null&&!r.date().isBefore(next.today),"Демо-время можно двигать только вперёд. Для возврата используйте сброс.");next.today=r.date();return commit(next);}
    @PostMapping("/reset") public synchronized Map<String,Object> reset() throws IOException {return commit(seed());}
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Map<String,String>> bad(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("message",e.getMessage()));}
    @ExceptionHandler(IOException.class) public ResponseEntity<Map<String,String>> io(IOException e){return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("message","Не удалось прочитать или сохранить локальные данные. Проверьте права на папку проекта."));}
}
