package ru.team3.rent;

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

@SpringBootTest
@AutoConfigureMockMvc
class PrototypeControllerTest {
    @Autowired MockMvc mvc;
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
        mvc.perform(post("/api/contracts/12/calculate").contentType("application/json").content("{\"revenue\":3450000,\"utilitiesStatus\":\"PAID\",\"rentStatus\":\"PAID\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].contract.proposedRent").value(170100.0)).andExpect(jsonPath("$.contracts[0].contract.confirmed").value(false));
        mvc.perform(post("/api/contracts/12/confirm").contentType("application/json").content("{\"draft\":\"Проверенное письмо\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].contract.confirmed").value(true)).andExpect(jsonPath("$.contracts[0].effectiveRent").value(150000.0));
        mvc.perform(post("/api/clock").contentType("application/json").content("{\"date\":\"2026-12-15\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.contracts[0].effectiveRent").value(170100.0));
    }
}
