package ru.team3.rent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.core.io.ClassPathResource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static ru.team3.rent.Domain.*;

@SpringBootTest
@AutoConfigureMockMvc
class PrototypeControllerTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    static final Path FILE;
    static {try{FILE=Files.createTempDirectory("rent-test-").resolve("state.json");}catch(IOException e){throw new ExceptionInInitializerError(e);}}
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r){r.add("prototype.data-file",()->FILE.toString());}
    @Test void flow() throws Exception {
        mvc.perform(post("/api/reset")).andExpect(status().isOk());
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(multipart("/api/upload").file(new MockMultipartFile("file","fake.pdf","application/pdf",new byte[]{1}))).andExpect(status().isBadRequest());
        byte[] sample;try(var in=new ClassPathResource("static/contract-12.pdf").getInputStream()){sample=in.readAllBytes();}
        mvc.perform(multipart("/api/upload").file(new MockMultipartFile("file","contract-12.pdf","application/pdf",sample))).andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].contract.id").value("12"));
        mvc.perform(post("/api/contracts/12/schedule").contentType("application/json").content("{\"date\":\"2026-12-15\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].reminder").value(true));
        String contractPath = "/api/contracts/12";
        mvc.perform(post(contractPath + "/calculate").contentType("application/json")
                .content("{\"revenue\":3450000,\"utilitiesAccrued\":10000,\"utilitiesPaid\":10000,\"rentPaid\":12000,\"expectedRentAccrued\":150000,\"period\":\"2026-12\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contracts[0].contract.proposedRent").value(170100.0))
                .andExpect(jsonPath("$.contracts[0].latestReview").doesNotExist());
        mvc.perform(post(contractPath + "/terms").contentType("application/json")
                .content("{\"baseRent\":150000,\"indexPercent\":6,\"revenuePercent\":5,\"revenueThreshold\":3000000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contracts[0].contract.proposedRent").value(166950.0));
        State storedDraft = mapper.readValue(FILE.toFile(), State.class);
        assertEquals(money("6"), storedDraft.contracts.get(0).indexPercent);
        assertEquals(money("12000"), storedDraft.contracts.get(0).paymentsByMonth.get("2026-12").rent().paid());
        assertTrue(storedDraft.contracts.get(0).draft.contains("166950.00"));
        String approval = "{\"draft\":\"Проверенное письмо\",\"reviewDate\":\"2026-12-15\"}";
        mvc.perform(post(contractPath + "/confirm").contentType("application/json").content(approval))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contracts[0].latestReview.rate").value(166950.0))
                .andExpect(jsonPath("$.contracts[0].contract.reviewDate").value("2027-12-15"))
                .andExpect(jsonPath("$.contracts[0].effectiveRent").value(150000.0))
                .andExpect(jsonPath("$.events").doesNotExist());
        mvc.perform(post(contractPath + "/confirm").contentType("application/json").content(approval))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/clock").contentType("application/json").content("{\"date\":\"2026-12-15\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].effectiveRent").value(166950.0));
        mvc.perform(post("/api/clock").contentType("application/json").content("{\"date\":\"2027-12-01\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].reminder").value(true));
    }
    @Test void loadsApprovedContractsFromThePreviousVersion() throws IOException {
        State legacy = seed();
        Contract contract = importSample(legacy);
        schedule(legacy, contract, contract.suggestedDate);
        submit(legacy, contract, new Inputs(money("3450000"), money("150000"), money("10000"), money("10000"), null, null));
        ObjectNode saved = mapper.valueToTree(legacy);
        ObjectNode oldContract = (ObjectNode) saved.get("contracts").get(0);
        oldContract.remove("completedReviews");
        oldContract.remove("paymentsByMonth");
        oldContract.put("accrued", 150000);
        oldContract.put("rentStatus", PAID);
        oldContract.put("rentDate", "2026-12-02");
        oldContract.put("utilitiesStatus", PAID);
        oldContract.put("utilitiesDate", "2026-12-02");
        oldContract.put("confirmed", true);
        oldContract.put("approvedOn", DEMO_START.toString());
        saved.putArray("events");
        Path file = FILE.resolveSibling("legacy.json");
        mapper.writeValue(file.toFile(), saved);
        PrototypeController restarted = new PrototypeController(mapper, file.toString());
        JsonNode migrated = mapper.valueToTree(restarted.get()).get("contracts").get(0);
        assertEquals("2027-12-15", migrated.at("/contract/reviewDate").asText());
        assertEquals(1, migrated.at("/contract/completedReviews").size());
        assertEquals(170100, migrated.at("/latestReview/rate").asInt());
        assertEquals(150000, migrated.get("effectiveRent").asInt());
        assertEquals(150000, migrated.at("/rentPayment/paid").asInt());
        assertEquals(0, migrated.at("/rentPayment/balance").asInt());
        assertTrue(migrated.get("utilitiesPayment").isNull());
        assertEquals(PAID, migrated.at("/contract/previousUtilitiesStatus").asText());
    }
}
