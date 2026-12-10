package com.example.kontoauszuege.controller;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.service.BankAccountService;
import com.example.kontoauszuege.service.BankStatementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(ApiJsonRoutingTest.StubServices.class)
class ApiJsonRoutingTest {

    @Autowired
    private WebApplicationContext applicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext).build();
    }

    @Test
    void bankStatementsAreReturnedAsJson() throws Exception {
        mockMvc.perform(get("/api/bank-statements")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void bankAccountsAreReturnedAsJson() throws Exception {
        mockMvc.perform(get("/api/bank-accounts")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @TestConfiguration
    static class StubServices {

        @Bean
        @Primary
        BankStatementService stubBankStatementService() {
            return new BankStatementService(null, null, null) {
                @Override
                public List<BankStatementDataObject> getStatements(
                        String filter, String iban, com.example.kontoauszuege.model.StatementMonthRange bookingDateRange) {
                    return List.of(new BankStatementDataObject());
                }
            };
        }

        @Bean
        @Primary
        BankAccountService stubBankAccountService() {
            return new BankAccountService(null) {
                @Override
                public List<BankAccountDataObject> getAllBankAccounts() {
                    return List.of(new BankAccountDataObject());
                }
            };
        }
    }
}
