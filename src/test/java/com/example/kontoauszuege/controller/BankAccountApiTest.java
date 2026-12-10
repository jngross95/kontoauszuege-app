package com.example.kontoauszuege.controller;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.service.BankAccountService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BankAccountApiTest {

    @Test
    void returnsAllBankAccountsFromService() {
        BankAccountDataObject account = new BankAccountDataObject();
        account.setName("Girokonto");
        BankAccountService service = new BankAccountService(null) {
            @Override
            public List<BankAccountDataObject> getAllBankAccounts() {
                return List.of(account);
            }
        };

        List<BankAccountDataObject> result = new BankAccountApi(service).getAllBankAccounts();

        assertEquals(List.of(account), result);
    }
}
